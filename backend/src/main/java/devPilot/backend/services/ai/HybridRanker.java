package devPilot.backend.services.ai;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import org.springframework.ai.document.Document;
import org.springframework.stereotype.Component;

/**
 * Fuses dense vector and lexical full-text retrieval lists using Reciprocal Rank Fusion (RRF).
 *
 * <p>Formula: {@code score(d) = sum(1.0 / (rrfK + rank_i(d)))} across lists where {@code rank_i}
 * is 1-indexed. Duplicate occurrences within a single list are ignored so a chunk cannot boost
 * its own score twice from the same branch.
 */
@Component
public class HybridRanker {

    public FusionResult fuse(
            List<Document> dense,
            List<Document> lexical,
            int limit,
            int rrfK) {
        List<Document> safeDense = dense == null ? List.of() : dense;
        List<Document> safeLexical = lexical == null ? List.of() : lexical;
        int effectiveK = rrfK > 0 ? rrfK : RagSettings.RRF_K;

        if (limit <= 0) {
            return new FusionResult(List.of(), safeDense.size(), safeLexical.size());
        }

        Map<String, ScoredEntry> entries = new LinkedHashMap<>();
        int[] orderCounter = { 0 };

        accumulate(entries, safeDense, effectiveK, orderCounter);
        accumulate(entries, safeLexical, effectiveK, orderCounter);

        List<ScoredEntry> ranked = new ArrayList<>(entries.values());
        ranked.sort(Comparator
                .comparingDouble(ScoredEntry::score).reversed()
                .thenComparingInt(ScoredEntry::bestRank)
                .thenComparingInt(ScoredEntry::firstSeenOrder));

        int resultSize = Math.min(limit, ranked.size());
        List<Document> fused = new ArrayList<>(resultSize);
        for (int i = 0; i < resultSize; i++) {
            fused.add(ranked.get(i).document());
        }

        return new FusionResult(fused, safeDense.size(), safeLexical.size());
    }

    private static void accumulate(
            Map<String, ScoredEntry> entries,
            List<Document> docs,
            int rrfK,
            int[] orderCounter) {
        Set<String> seenInList = new HashSet<>();
        int rank = 0;

        for (Document doc : docs) {
            if (doc == null) {
                continue;
            }
            String key = dedupeKey(doc);
            if (!seenInList.add(key)) {
                continue;
            }
            rank++;
            double contribution = 1.0 / (rrfK + rank);

            ScoredEntry existing = entries.get(key);
            if (existing == null) {
                entries.put(key, new ScoredEntry(doc, contribution, rank, orderCounter[0]++));
            } else {
                existing.addScore(contribution, rank);
            }
        }
    }

    static String dedupeKey(Document doc) {
        String id = doc.getId();
        if (id != null && !id.isBlank()) {
            return "id:" + id.trim();
        }
        Map<String, Object> meta = doc.getMetadata();
        if (meta != null && meta.containsKey(RagSettings.METADATA_FILE_PATH)) {
            return "loc:"
                    + Objects.toString(meta.get(RagSettings.METADATA_REPO_ID), "")
                    + ':'
                    + Objects.toString(meta.get(RagSettings.METADATA_FILE_PATH), "")
                    + ':'
                    + Objects.toString(meta.get(RagSettings.METADATA_START_LINE), "")
                    + ':'
                    + Objects.toString(meta.get(RagSettings.METADATA_END_LINE), "")
                    + ':'
                    + Objects.toString(meta.get(RagSettings.METADATA_CHUNK_INDEX), "");
        }
        return "text:" + Objects.hashCode(doc.getText());
    }

    public record FusionResult(
            List<Document> documents,
            int denseHits,
            int lexicalHits) {
        public int fusedCount() {
            return documents.size();
        }
    }

    private static final class ScoredEntry {
        private final Document document;
        private double score;
        private int bestRank;
        private final int firstSeenOrder;

        private ScoredEntry(Document document, double score, int bestRank, int firstSeenOrder) {
            this.document = document;
            this.score = score;
            this.bestRank = bestRank;
            this.firstSeenOrder = firstSeenOrder;
        }

        private void addScore(double contribution, int rank) {
            this.score += contribution;
            if (rank < this.bestRank) {
                this.bestRank = rank;
            }
        }

        private Document document() {
            return document;
        }

        private double score() {
            return score;
        }

        private int bestRank() {
            return bestRank;
        }

        private int firstSeenOrder() {
            return firstSeenOrder;
        }
    }
}
