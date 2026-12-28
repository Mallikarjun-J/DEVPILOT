package devPilot.backend.services.ai;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.ai.document.Document;

import devPilot.backend.services.ai.HybridRanker.FusionResult;

class HybridRankerTest {

    private final HybridRanker ranker = new HybridRanker();

    @Test
    void boostsDocumentsPresentInBothBranches() {
        Document denseOnly = doc("d1", "dense only");
        Document overlap = doc("d2", "both dense and lexical");
        Document lexicalOnly = doc("d3", "lexical exact identifier");

        // overlap is #2 in dense and #2 in lexical -> 2/(60+2) > 1/(60+1)
        FusionResult result = ranker.fuse(
                List.of(denseOnly, overlap),
                List.of(lexicalOnly, overlap),
                8,
                60);

        assertEquals(2, result.denseHits());
        assertEquals(2, result.lexicalHits());
        assertEquals(3, result.fusedCount());
        assertEquals("d2", result.documents().get(0).getId());
    }

    @Test
    void ignoresDuplicateEntriesWithinSingleList() {
        Document repeated = doc("dup", "repeated inside dense list");
        Document other = doc("other", "first in lexical");

        FusionResult result = ranker.fuse(
                List.of(repeated, repeated, repeated),
                List.of(other),
                8,
                60);

        assertEquals(2, result.fusedCount());
        // Tied at 1/(60+1) each with bestRank=1 -> deterministic first-seen order keeps dense hit first.
        assertEquals("dup", result.documents().get(0).getId());
        assertEquals("other", result.documents().get(1).getId());
    }

    @Test
    void respectsTopKLimitAndHandlesEmptyOrNullInputs() {
        List<Document> dense = List.of(doc("1", "a"), doc("2", "b"), doc("3", "c"));
        List<Document> lexical = List.of(doc("4", "d"), doc("5", "e"));

        FusionResult capped = ranker.fuse(dense, lexical, 3, 60);
        assertEquals(3, capped.fusedCount());

        FusionResult empty = ranker.fuse(null, List.of(), 8, 60);
        assertTrue(empty.documents().isEmpty());
        assertEquals(0, empty.denseHits());
        assertEquals(0, empty.lexicalHits());

        FusionResult zeroLimit = ranker.fuse(dense, lexical, 0, 60);
        assertTrue(zeroLimit.documents().isEmpty());
    }

    @Test
    void breaksTiesDeterministicallyByBestRankThenInsertionOrder() {
        Document denseSecond = doc("dense-2", "rank 2 in dense");
        Document denseFirst = doc("dense-1", "rank 1 in dense");
        Document lexFirst = doc("lex-1", "rank 1 in lexical");

        FusionResult result = ranker.fuse(
                List.of(denseFirst, denseSecond),
                List.of(lexFirst),
                8,
                60);

        assertEquals(List.of("dense-1", "lex-1", "dense-2"),
                result.documents().stream().map(Document::getId).toList());
    }

    private static Document doc(String id, String text) {
        return new Document(id, text, Map.of(
                RagSettings.METADATA_REPO_ID, "repo-1",
                RagSettings.METADATA_FILE_PATH, id + ".java",
                RagSettings.METADATA_START_LINE, 1,
                RagSettings.METADATA_END_LINE, 5));
    }
}
