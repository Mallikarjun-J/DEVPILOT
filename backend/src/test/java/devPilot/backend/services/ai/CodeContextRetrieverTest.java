package devPilot.backend.services.ai;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.ArgumentMatchers;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.jdbc.BadSqlGrammarException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

import tools.jackson.databind.json.JsonMapper;

import devPilot.backend.dto.CitationDto;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;

@ExtendWith(MockitoExtension.class)
class CodeContextRetrieverTest {

    @Mock
    private VectorStore vectorStore;

    @Mock
    private JdbcTemplate jdbcTemplate;

    private SimpleMeterRegistry meterRegistry;
    private CodeContextRetriever retriever;

    @BeforeEach
    void setUp() {
        meterRegistry = new SimpleMeterRegistry();
        JsonMapper jsonMapper = JsonMapper.builder().build();
        CitationMapper citationMapper = new CitationMapper(jsonMapper);
        HybridRanker hybridRanker = new HybridRanker();
        retriever = new CodeContextRetriever(
                vectorStore, jdbcTemplate, citationMapper, jsonMapper, hybridRanker, meterRegistry);
    }

    @Test
    void returnsNoMatchesForBlankQuestionWithoutQueryingStores() {
        RetrievedContext result = retriever.retrieve(UUID.randomUUID(), "   ");

        assertTrue(result.citations().isEmpty());
        assertEquals("(no matching code chunks found)", result.contextText());
        verifyNoInteractions(vectorStore, jdbcTemplate);
    }

    @Test
    void fusesDenseAndLexicalResultsAndMapsLineCitations() {
        UUID repoId = UUID.randomUUID();
        Document shared = new Document("shared-id", "// File: A.java\nclass A {}", Map.of(
                RagSettings.METADATA_REPO_ID, repoId.toString(),
                RagSettings.METADATA_FILE_PATH, "src/A.java",
                RagSettings.METADATA_START_LINE, 10,
                RagSettings.METADATA_END_LINE, 25,
                RagSettings.METADATA_LANGUAGE, "java"));
        Document denseOnly = new Document("dense-id", "// File: B.java\nclass B {}", Map.of(
                RagSettings.METADATA_REPO_ID, repoId.toString(),
                RagSettings.METADATA_FILE_PATH, "src/B.java",
                RagSettings.METADATA_START_LINE, 1,
                RagSettings.METADATA_END_LINE, 12,
                RagSettings.METADATA_LANGUAGE, "java"));

        when(vectorStore.similaritySearch(any(SearchRequest.class)))
                .thenReturn(List.of(denseOnly, shared));

        when(jdbcTemplate.query(
                anyString(),
                ArgumentMatchers.<RowMapper<Document>>any(),
                any(), any(), any()))
                .thenAnswer(invocation -> {
                    @SuppressWarnings("unchecked")
                    RowMapper<Document> mapper = invocation.getArgument(1);
                    ResultSet rs = mock(ResultSet.class);
                    when(rs.getString("id")).thenReturn("shared-id");
                    when(rs.getString("content")).thenReturn("// File: A.java\nclass A {}");
                    when(rs.getString("metadata")).thenReturn("""
                            {"repoId":"%s","filePath":"src/A.java","startLine":10,"endLine":25,"language":"java"}
                            """.formatted(repoId));
                    return List.of(mapper.mapRow(rs, 0));
                });

        RetrievedContext context = retriever.retrieve(repoId, "Where is cancelIndexing defined?");

        ArgumentCaptor<SearchRequest> requestCaptor = ArgumentCaptor.forClass(SearchRequest.class);
        verify(vectorStore).similaritySearch(requestCaptor.capture());
        assertEquals(RagSettings.CANDIDATE_TOP_K, requestCaptor.getValue().getTopK());

        assertEquals(2, context.citations().size());
        // Shared chunk appeared in both branches -> boosted to position 0.
        assertEquals(new CitationDto("src/A.java", 10, 25, "java"), context.citations().get(0));
        assertEquals(new CitationDto("src/B.java", 1, 12, "java"), context.citations().get(1));
        assertTrue(context.contextText().contains("class A {}"));
        assertTrue(context.contextText().contains("class B {}"));
    }

    @Test
    void degradesGracefullyToDenseOnlyWhenFtsColumnIsMissing() {
        UUID repoId = UUID.randomUUID();
        Document denseDoc = new Document("d1", "server.servlet.session.cookie.name=DEVPILOT_SESSION", Map.of(
                RagSettings.METADATA_REPO_ID, repoId.toString(),
                RagSettings.METADATA_FILE_PATH, "application.properties",
                RagSettings.METADATA_START_LINE, 6,
                RagSettings.METADATA_END_LINE, 6,
                RagSettings.METADATA_LANGUAGE, "properties"));

        when(vectorStore.similaritySearch(any(SearchRequest.class))).thenReturn(List.of(denseDoc));
        when(jdbcTemplate.query(
                anyString(),
                ArgumentMatchers.<RowMapper<Document>>any(),
                any(), any(), any()))
                .thenThrow(new BadSqlGrammarException(
                        "lexical",
                        "SELECT ...",
                        new SQLException("column content_tsv does not exist")));

        RetrievedContext context = retriever.retrieve(repoId, "DEVPILOT_SESSION cookie");

        assertEquals(1, context.citations().size());
        assertEquals("application.properties", context.citations().get(0).filePath());
        assertTrue(context.contextText().contains("DEVPILOT_SESSION"));
        assertEquals(1.0, meterRegistry.counter(RagMetrics.RETRIEVAL_FTS_FALLBACKS).count(), 1e-9);
        assertEquals(1L, meterRegistry.get(RagMetrics.RETRIEVAL_DURATION)
                .tag(RagMetrics.TAG_MODE, "dense_fallback").timer().count());
    }

    @Test
    void returnsNoMatchesWhenBothStoresAreEmpty() {
        UUID repoId = UUID.randomUUID();
        when(vectorStore.similaritySearch(any(SearchRequest.class))).thenReturn(List.of());
        when(jdbcTemplate.query(
                anyString(),
                ArgumentMatchers.<RowMapper<Document>>any(),
                any(), any(), any()))
                .thenReturn(List.of());

        RetrievedContext context = retriever.retrieve(repoId, "missingSymbolXYZ");

        assertTrue(context.citations().isEmpty());
        assertEquals("(no matching code chunks found)", context.contextText());
    }

    @Test
    void buildsSafeLexicalOrQueryStrippingStopWords() {
        assertEquals("devpilot_session OR configured",
                CodeContextRetriever.buildLexicalOrQuery("Where is DEVPILOT_SESSION configured?"));
        assertEquals("cancelindexing OR stop OR job",
                CodeContextRetriever.buildLexicalOrQuery("How does cancelIndexing stop a job?"));
        assertNull(CodeContextRetriever.buildLexicalOrQuery("what is this?"));
        assertNull(CodeContextRetriever.buildLexicalOrQuery("   "));
    }
}
