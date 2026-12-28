package devPilot.backend.eval;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.InputStream;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;

import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

import devPilot.backend.dto.CitationDto;
import devPilot.backend.eval.RagEvalMetrics.CaseScore;
import devPilot.backend.eval.RagEvalMetrics.EvalCase;
import devPilot.backend.eval.RagEvalMetrics.EvalObservation;
import devPilot.backend.eval.RagEvalMetrics.EvalSummary;

class RagEvalMetricsTest {

    @Test
    void goldenDatasetIsWellFormedAndHasMinimumCoverage() throws Exception {
        JsonMapper mapper = JsonMapper.builder().build();
        List<EvalCase> cases;
        try (InputStream in = getClass().getResourceAsStream("/eval/devpilot-eval.json")) {
            assertTrue(in != null, "Expected /eval/devpilot-eval.json on test classpath");
            cases = mapper.readValue(in, new TypeReference<>() {});
        }

        assertTrue(cases.size() >= 30, "Expected at least 30 golden eval questions");
        Set<String> ids = new HashSet<>();
        for (EvalCase c : cases) {
            assertTrue(ids.add(c.id()), "Duplicate eval case id: " + c.id());
            assertTrue(c.question() != null && !c.question().isBlank());
            if (c.unanswerable()) {
                assertTrue(c.expectedFiles().isEmpty(), "Unanswerable case should have empty expectedFiles: " + c.id());
            } else {
                assertFalse(c.expectedFiles().isEmpty(), "Answerable case requires expectedFiles: " + c.id());
            }
        }
    }

    @Test
    void deduplicatesMultipleChunksFromSameFileAndComputesMetricsCorrectly() {
        EvalCase c1 = new EvalCase(
                "q1", "exact_symbol", "Where is RRF_K?",
                List.of("backend/src/main/java/devPilot/backend/services/ai/RagSettings.java",
                        "backend/src/main/java/devPilot/backend/services/ai/HybridRanker.java"),
                "RRF_K", false);

        // First two chunks come from wrong file -> unique rank 1 is Wrong.java, unique rank 2 is RagSettings.java, rank 3 is HybridRanker.java
        List<CitationDto> citations = List.of(
                new CitationDto("src/Wrong.java", 1, 5, "java"),
                new CitationDto("src/Wrong.java", 10, 20, "java"),
                new CitationDto("backend/src/main/java/devPilot/backend/services/ai/RagSettings.java", 1, 15, "java"),
                new CitationDto("backend/src/main/java/devPilot/backend/services/ai/HybridRanker.java", 1, 40, "java"));
        String context = "src/Wrong.java\nbackend/src/main/java/devPilot/backend/services/ai/RagSettings.java\nbackend/src/main/java/devPilot/backend/services/ai/HybridRanker.java";

        CaseScore score = RagEvalMetrics.scoreCase(new EvalObservation(c1, citations, context, 42.0));

        assertFalse(score.hitAt1());
        assertTrue(score.hitAt5());
        assertEquals(1.0, score.recallAt8(), 1e-9);
        assertEquals(0.5, score.reciprocalRank(), 1e-9); // rank 2 unique file
        assertTrue(score.citationValid());
    }

    @Test
    void summarizesComparisonAndFormatsMarkdownTable() {
        EvalCase c1 = new EvalCase("q1", "exact_symbol", "Q1", List.of("a.java"), "A", false);
        EvalCase cNeg = new EvalCase("n1", "unanswerable", "N1", List.of(), null, true);

        EvalSummary baseline = RagEvalMetrics.summarize("Dense-only", List.of(
                new EvalObservation(c1, List.of(new CitationDto("b.java", 1, 2, "java"),
                        new CitationDto("a.java", 1, 2, "java")), "b.java\na.java", 80.0),
                new EvalObservation(cNeg, List.of(), "", 100.0)));
        EvalSummary hybrid = RagEvalMetrics.summarize("Hybrid RRF", List.of(
                new EvalObservation(c1, List.of(new CitationDto("a.java", 1, 2, "java")), "a.java", 50.0),
                new EvalObservation(cNeg, List.of(), "", 60.0)));

        assertEquals(0.0, baseline.hitAt1(), 1e-9);
        assertEquals(1.0, hybrid.hitAt1(), 1e-9);
        assertEquals(0.5, baseline.mrr(), 1e-9);
        assertEquals(1.0, hybrid.mrr(), 1e-9);
        assertEquals(1, baseline.answerableCount());
        assertEquals(1, baseline.unanswerableCount());
        assertEquals(50.0, hybrid.medianLatencyMs(), 1e-9);
        assertEquals(60.0, hybrid.p95LatencyMs(), 1e-9);

        String table = RagEvalMetrics.formatMarkdownComparison(baseline, hybrid);
        assertTrue(table.contains("| Metric | Dense-only | Hybrid RRF | Delta |"));
        assertTrue(table.contains("| Hit@1 | 0.000 | 1.000 | +1.000 |"));
    }
}
