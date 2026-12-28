package devPilot.backend.eval;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import devPilot.backend.dto.CitationDto;

/**
 * Computes retrieval quality metrics (Hit@1, Hit@5, Recall@8, MRR, citation validity,
 * median/p95 latency) and renders a Markdown comparison table for eval reports.
 */
public final class RagEvalMetrics {

    private RagEvalMetrics() {
    }

    public static CaseScore scoreCase(EvalObservation observation) {
        EvalCase evalCase = observation.evalCase();
        List<CitationDto> citations = observation.citations() == null ? List.of() : observation.citations();
        String contextText = observation.contextText() == null ? "" : observation.contextText();

        boolean citationValid = allCitationsPresentInContext(citations, contextText);

        if (evalCase.unanswerable()) {
            return new CaseScore(
                    evalCase.id(),
                    evalCase.category(),
                    true,
                    false,
                    false,
                    0.0,
                    0.0,
                    citationValid,
                    observation.latencyMs());
        }

        List<String> rankedFiles = rankedUniquePaths(citations);
        List<String> expected = normalizeAll(evalCase.expectedFiles());

        int firstHitRank = 0;
        Set<String> matchedExpected = new LinkedHashSet<>();

        for (int i = 0; i < rankedFiles.size(); i++) {
            String actual = rankedFiles.get(i);
            for (String exp : expected) {
                if (pathsMatch(actual, exp)) {
                    if (firstHitRank == 0) {
                        firstHitRank = i + 1;
                    }
                    if (i < 8) {
                        matchedExpected.add(exp);
                    }
                }
            }
        }

        boolean hitAt1 = firstHitRank == 1;
        boolean hitAt5 = firstHitRank >= 1 && firstHitRank <= 5;
        double recallAt8 = expected.isEmpty() ? 0.0 : (double) matchedExpected.size() / expected.size();
        double rr = firstHitRank == 0 ? 0.0 : 1.0 / firstHitRank;

        return new CaseScore(
                evalCase.id(),
                evalCase.category(),
                false,
                hitAt1,
                hitAt5,
                recallAt8,
                rr,
                citationValid,
                observation.latencyMs());
    }

    public static EvalSummary summarize(String mode, List<EvalObservation> observations) {
        List<CaseScore> scores = observations.stream().map(RagEvalMetrics::scoreCase).toList();
        List<CaseScore> answerable = scores.stream().filter(s -> !s.unanswerable()).toList();
        int unanswerableCount = scores.size() - answerable.size();

        double hitAt1 = averageBoolean(answerable.stream().map(CaseScore::hitAt1).toList());
        double hitAt5 = averageBoolean(answerable.stream().map(CaseScore::hitAt5).toList());
        double recallAt8 = answerable.stream().mapToDouble(CaseScore::recallAt8).average().orElse(0.0);
        double mrr = answerable.stream().mapToDouble(CaseScore::reciprocalRank).average().orElse(0.0);
        double citationValidity = computeCitationValidityRate(observations);

        List<Double> latencies = new ArrayList<>(observations.stream().map(EvalObservation::latencyMs).toList());
        double median = percentile(latencies, 0.50);
        double p95 = percentile(latencies, 0.95);

        return new EvalSummary(
                mode,
                answerable.size(),
                unanswerableCount,
                hitAt1,
                hitAt5,
                recallAt8,
                mrr,
                citationValidity,
                median,
                p95);
    }

    public static String formatMarkdownComparison(EvalSummary baseline, EvalSummary upgraded) {
        return """
                | Metric | %s | %s | Delta |
                | :--- | ---: | ---: | ---: |
                | Hit@1 | %.3f | %.3f | %+.3f |
                | Hit@5 | %.3f | %.3f | %+.3f |
                | Recall@8 | %.3f | %.3f | %+.3f |
                | MRR | %.3f | %.3f | %+.3f |
                | Citation validity | %.3f | %.3f | %+.3f |
                | Median latency (ms) | %.1f | %.1f | %+.1f |
                | p95 latency (ms) | %.1f | %.1f | %+.1f |
                | Cases (answerable / unanswerable) | %d / %d | %d / %d | — |
                """.formatted(
                baseline.mode(), upgraded.mode(),
                baseline.hitAt1(), upgraded.hitAt1(), upgraded.hitAt1() - baseline.hitAt1(),
                baseline.hitAt5(), upgraded.hitAt5(), upgraded.hitAt5() - baseline.hitAt5(),
                baseline.recallAt8(), upgraded.recallAt8(), upgraded.recallAt8() - baseline.recallAt8(),
                baseline.mrr(), upgraded.mrr(), upgraded.mrr() - baseline.mrr(),
                baseline.citationValidityRate(), upgraded.citationValidityRate(),
                upgraded.citationValidityRate() - baseline.citationValidityRate(),
                baseline.medianLatencyMs(), upgraded.medianLatencyMs(),
                upgraded.medianLatencyMs() - baseline.medianLatencyMs(),
                baseline.p95LatencyMs(), upgraded.p95LatencyMs(),
                upgraded.p95LatencyMs() - baseline.p95LatencyMs(),
                baseline.answerableCount(), baseline.unanswerableCount(),
                upgraded.answerableCount(), upgraded.unanswerableCount());
    }

    static double percentile(List<Double> values, double p) {
        if (values == null || values.isEmpty()) {
            return 0.0;
        }
        List<Double> sorted = new ArrayList<>(values);
        Collections.sort(sorted);
        int index = (int) Math.ceil(p * sorted.size()) - 1;
        int clamped = Math.max(0, Math.min(sorted.size() - 1, index));
        return sorted.get(clamped);
    }

    private static double computeCitationValidityRate(List<EvalObservation> observations) {
        int totalCitations = 0;
        int validCitations = 0;
        for (EvalObservation observation : observations) {
            List<CitationDto> citations = observation.citations() == null ? List.of() : observation.citations();
            String context = observation.contextText() == null ? "" : observation.contextText();
            for (CitationDto citation : citations) {
                totalCitations++;
                if (citation != null && citation.filePath() != null && !citation.filePath().isBlank()
                        && context.contains(citation.filePath())) {
                    validCitations++;
                }
            }
        }
        return totalCitations == 0 ? 1.0 : (double) validCitations / totalCitations;
    }

    private static boolean allCitationsPresentInContext(List<CitationDto> citations, String contextText) {
        for (CitationDto citation : citations) {
            if (citation == null || citation.filePath() == null || citation.filePath().isBlank()) {
                return false;
            }
            if (!contextText.contains(citation.filePath())) {
                return false;
            }
        }
        return true;
    }

    private static List<String> rankedUniquePaths(List<CitationDto> citations) {
        Set<String> seen = new LinkedHashSet<>();
        for (CitationDto citation : citations) {
            if (citation != null && citation.filePath() != null && !citation.filePath().isBlank()) {
                seen.add(normalizePath(citation.filePath()));
            }
        }
        return new ArrayList<>(seen);
    }

    private static List<String> normalizeAll(List<String> paths) {
        if (paths == null || paths.isEmpty()) {
            return List.of();
        }
        Set<String> normalized = new LinkedHashSet<>();
        for (String path : paths) {
            if (path != null && !path.isBlank()) {
                normalized.add(normalizePath(path));
            }
        }
        return new ArrayList<>(normalized);
    }

    private static String normalizePath(String path) {
        String clean = path.replace('\\', '/').trim();
        while (clean.startsWith("/")) {
            clean = clean.substring(1);
        }
        return clean.toLowerCase(Locale.ROOT);
    }

    private static boolean pathsMatch(String actual, String expected) {
        return actual.equals(expected)
                || actual.endsWith("/" + expected)
                || expected.endsWith("/" + actual);
    }

    private static double averageBoolean(List<Boolean> flags) {
        if (flags.isEmpty()) {
            return 0.0;
        }
        long hits = flags.stream().filter(Boolean::booleanValue).count();
        return (double) hits / flags.size();
    }

    public record EvalCase(
            String id,
            String category,
            String question,
            List<String> expectedFiles,
            String expectedSymbol,
            boolean unanswerable) {
    }

    public record EvalObservation(
            EvalCase evalCase,
            List<CitationDto> citations,
            String contextText,
            double latencyMs) {
    }

    public record CaseScore(
            String id,
            String category,
            boolean unanswerable,
            boolean hitAt1,
            boolean hitAt5,
            double recallAt8,
            double reciprocalRank,
            boolean citationValid,
            double latencyMs) {
    }

    public record EvalSummary(
            String mode,
            int answerableCount,
            int unanswerableCount,
            double hitAt1,
            double hitAt5,
            double recallAt8,
            double mrr,
            double citationValidityRate,
            double medianLatencyMs,
            double p95LatencyMs) {
    }
}
