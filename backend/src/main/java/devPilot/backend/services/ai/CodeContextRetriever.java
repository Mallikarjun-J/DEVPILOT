package devPilot.backend.services.ai;

import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.ai.vectorstore.filter.FilterExpressionBuilder;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import tools.jackson.core.JacksonException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

import devPilot.backend.services.ai.HybridRanker.FusionResult;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * Retrieves the most relevant code chunks for a repository question using hybrid search:
 * dense pgvector cosine similarity + PostgreSQL full-text search ({@code content_tsv}),
 * merged via Reciprocal Rank Fusion (RRF).
 *
 * <p>Degrades gracefully to dense-only retrieval if the FTS column/index migration has not
 * been applied to the database yet.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class CodeContextRetriever {

    private static final String NO_MATCHES = "(no matching code chunks found)";
    private static final int MAX_LEXICAL_TERMS = 12;
    private static final Pattern TOKEN_PATTERN = Pattern.compile("[A-Za-z0-9_]+");

    private static final Set<String> STOP_WORDS = Set.of(
            "the", "and", "for", "with", "that", "this", "from", "into", "about",
            "how", "does", "where", "what", "when", "why", "who", "which",
            "are", "was", "were", "can", "could", "would", "should", "will",
            "have", "has", "had", "not", "but", "your", "our", "there", "here",
            "is", "in", "on", "at", "to", "of", "by", "as", "an", "or", "be",
            "do", "it", "we", "me", "my", "us", "file", "files", "code", "repo", "repository");

    private static final String LEXICAL_SEARCH_SQL = """
            WITH q AS (
                SELECT websearch_to_tsquery('simple', ?) AS query
            )
            SELECT v.id::text AS id,
                   v.content AS content,
                   v.metadata::text AS metadata
            FROM public.vector_store v, q
            WHERE v.metadata->>'repoId' = ?
              AND v.content_tsv @@ q.query
            ORDER BY ts_rank_cd(v.content_tsv, q.query) DESC
            LIMIT ?
            """;

    private static final TypeReference<Map<String, Object>> METADATA_TYPE = new TypeReference<>() {};

    private final VectorStore vectorStore;
    private final JdbcTemplate jdbcTemplate;
    private final CitationMapper citationMapper;
    private final JsonMapper jsonMapper;
    private final HybridRanker hybridRanker;
    private final MeterRegistry meterRegistry;

    public RetrievedContext retrieve(UUID repositoryId, String question) {
        return retrieveWithMode(repositoryId, question, true);
    }

    /**
     * Dense-only retrieval baseline used by the evaluation harness to compare against hybrid RRF.
     */
    public RetrievedContext retrieveDenseOnly(UUID repositoryId, String question) {
        return retrieveWithMode(repositoryId, question, false);
    }

    private RetrievedContext retrieveWithMode(UUID repositoryId, String question, boolean useHybrid) {
        if (question == null || question.isBlank()) {
            return new RetrievedContext(List.of(), NO_MATCHES);
        }

        Timer.Sample sample = Timer.start(meterRegistry);
        long startNanos = System.nanoTime();
        String repoId = repositoryId.toString();
        String mode = useHybrid ? "hybrid" : "dense_only";

        List<Document> documents;
        int denseHits;
        int lexicalHits = 0;

        if (useHybrid) {
            List<Document> denseResults = searchDense(repoId, question, RagSettings.CANDIDATE_TOP_K);
            LexicalResult lexical = searchLexical(repoId, question);
            if (lexical.fallback()) {
                mode = "dense_fallback";
            }
            FusionResult fusion = hybridRanker.fuse(
                    denseResults,
                    lexical.documents(),
                    RagSettings.TOP_K_CHUNKS,
                    RagSettings.RRF_K);
            documents = fusion.documents();
            denseHits = fusion.denseHits();
            lexicalHits = fusion.lexicalHits();
        } else {
            documents = searchDense(repoId, question, RagSettings.TOP_K_CHUNKS);
            denseHits = documents.size();
        }

        sample.stop(Timer.builder(RagMetrics.RETRIEVAL_DURATION)
                .tag(RagMetrics.TAG_MODE, mode)
                .register(meterRegistry));

        long elapsedMs = (System.nanoTime() - startNanos) / 1_000_000L;
        log.info(
                "Retrieval repo={} mode={} dense={} lexical={} fused={} latencyMs={}",
                repoId, mode, denseHits, lexicalHits, documents.size(), elapsedMs);

        var citations = documents.stream()
                .map(citationMapper::fromDocument)
                .distinct()
                .toList();

        var contextText = documents.stream()
                .map(Document::getText)
                .collect(Collectors.joining("\n\n---\n\n"));

        if (contextText.isBlank()) {
            contextText = NO_MATCHES;
        }

        return new RetrievedContext(citations, contextText);
    }

    private List<Document> searchDense(String repoId, String question, int topK) {
        var filter = new FilterExpressionBuilder()
                .eq(RagSettings.METADATA_REPO_ID, repoId)
                .build();

        var search = SearchRequest.builder()
                .query(question)
                .topK(topK)
                .filterExpression(filter)
                .build();

        List<Document> results = vectorStore.similaritySearch(search);
        return results == null ? List.of() : results;
    }

    private LexicalResult searchLexical(String repoId, String question) {
        String orQuery = buildLexicalOrQuery(question);
        if (orQuery == null) {
            return new LexicalResult(List.of(), false);
        }

        try {
            List<Document> docs = jdbcTemplate.query(
                    LEXICAL_SEARCH_SQL,
                    (rs, rowNum) -> new Document(
                            rs.getString("id"),
                            nullSafeText(rs.getString("content")),
                            parseMetadata(rs.getString("metadata"))),
                    orQuery,
                    repoId,
                    RagSettings.CANDIDATE_TOP_K);
            return new LexicalResult(docs, false);
        } catch (DataAccessException ex) {
            meterRegistry.counter(RagMetrics.RETRIEVAL_FTS_FALLBACKS).increment();
            log.warn(
                    "Lexical FTS retrieval unavailable for repo {}, falling back to dense-only: {}",
                    repoId, ex.getMessage());
            return new LexicalResult(List.of(), true);
        }
    }

    /**
     * Converts a natural-language question into a safe OR query for PostgreSQL
     * {@code websearch_to_tsquery('simple', ?)} so distinctive code identifiers match even
     * when question filler words are absent from the source chunk.
     */
    static String buildLexicalOrQuery(String question) {
        if (question == null || question.isBlank()) {
            return null;
        }

        Set<String> terms = new LinkedHashSet<>();
        Matcher matcher = TOKEN_PATTERN.matcher(question);
        while (matcher.find() && terms.size() < MAX_LEXICAL_TERMS) {
            String token = matcher.group().toLowerCase(Locale.ROOT);
            if (token.length() < 2 || STOP_WORDS.contains(token)) {
                continue;
            }
            terms.add(token);
        }

        return terms.isEmpty() ? null : String.join(" OR ", terms);
    }

    private Map<String, Object> parseMetadata(String metadataJson) {
        if (metadataJson == null || metadataJson.isBlank()) {
            return Map.of();
        }
        try {
            Map<String, Object> parsed = jsonMapper.readValue(metadataJson, METADATA_TYPE);
            if (parsed == null || parsed.isEmpty()) {
                return Map.of();
            }
            Map<String, Object> cleaned = new HashMap<>();
            for (Map.Entry<String, Object> entry : parsed.entrySet()) {
                if (entry.getKey() != null && entry.getValue() != null) {
                    cleaned.put(entry.getKey(), entry.getValue());
                }
            }
            return cleaned;
        } catch (JacksonException ex) {
            return Map.of();
        }
    }

    private static String nullSafeText(String content) {
        return content == null ? "" : content;
    }

    private record LexicalResult(List<Document> documents, boolean fallback) {
    }
}
