package devPilot.backend.eval;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

import devPilot.backend.eval.RagEvalMetrics.EvalCase;
import devPilot.backend.eval.RagEvalMetrics.EvalObservation;
import devPilot.backend.eval.RagEvalMetrics.EvalSummary;
import devPilot.backend.services.ai.CodeContextRetriever;
import devPilot.backend.services.ai.RetrievedContext;

/**
 * Repeatable live evaluation comparing dense-only baseline vs hybrid RRF retrieval.
 *
 * <p>Skipped automatically during normal {@code mvnw test}. Run on demand with:
 * <pre>
 * .\mvnw.cmd test -Dtest=LiveRagEvalTest -Deval.repoId=&lt;indexed-devpilot-repo-uuid&gt;
 * </pre>
 */
@Tag("eval")
@EnabledIfSystemProperty(named = "eval.repoId", matches = ".+")
@SpringBootTest
class LiveRagEvalTest {

    @Autowired
    private CodeContextRetriever codeContextRetriever;

    @Autowired
    private JsonMapper jsonMapper;

    @Test
    void comparesDenseOnlyBaselineAgainstHybridRrf() throws Exception {
        UUID repoId = UUID.fromString(System.getProperty("eval.repoId"));
        List<EvalCase> cases;
        try (InputStream in = getClass().getResourceAsStream("/eval/devpilot-eval.json")) {
            cases = jsonMapper.readValue(in, new TypeReference<>() {});
        }

        List<EvalObservation> baselineObs = new ArrayList<>();
        List<EvalObservation> hybridObs = new ArrayList<>();

        for (EvalCase evalCase : cases) {
            long t0 = System.nanoTime();
            RetrievedContext dense = codeContextRetriever.retrieveDenseOnly(repoId, evalCase.question());
            double denseMs = (System.nanoTime() - t0) / 1_000_000.0;
            baselineObs.add(new EvalObservation(evalCase, dense.citations(), dense.contextText(), denseMs));

            long t1 = System.nanoTime();
            RetrievedContext hybrid = codeContextRetriever.retrieve(repoId, evalCase.question());
            double hybridMs = (System.nanoTime() - t1) / 1_000_000.0;
            hybridObs.add(new EvalObservation(evalCase, hybrid.citations(), hybrid.contextText(), hybridMs));
        }

        EvalSummary baseline = RagEvalMetrics.summarize("Dense-only", baselineObs);
        EvalSummary upgraded = RagEvalMetrics.summarize("Hybrid RRF", hybridObs);

        System.out.println("\n=== DevPilot RAG Evaluation Report (repo=" + repoId + ") ===\n");
        System.out.println(RagEvalMetrics.formatMarkdownComparison(baseline, upgraded));
    }
}
