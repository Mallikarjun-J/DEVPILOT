package devPilot.backend.services.indexing;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.ai.document.Document;

import devPilot.backend.services.ai.RagSettings;

class CodeChunkerTest {

    private final CodeFileFilter fileFilter = new CodeFileFilter();

    @Test
    void returnsEmptyForNullOrBlankContent() {
        CodeChunker chunker = new CodeChunker(2400, fileFilter);

        assertTrue(chunker.chunkFile("repo-1", "src/Empty.java", null).isEmpty());
        assertTrue(chunker.chunkFile("repo-1", "src/Empty.java", "").isEmpty());
        assertTrue(chunker.chunkFile("repo-1", "src/Empty.java", "   \n\t\r\n  ").isEmpty());
    }

    @Test
    void splitsJavaMethodsWithAccurateLineRangesAndSymbols() {
        String source = """
                package devpilot.demo;

                public class SampleService {
                    public String alphaMethod() {
                        String stepOne = "first operation value";
                        String stepTwo = "second operation value";
                        return stepOne + stepTwo;
                    }

                    /**
                     * Handles beta computation.
                     */
                    @Deprecated
                    public String betaMethod() {
                        String betaOne = "beta operation payload one";
                        String betaTwo = "beta operation payload two";
                        return betaOne + betaTwo;
                    }
                }
                """;

        CodeChunker chunker = new CodeChunker(220, fileFilter);
        List<Document> chunks = chunker.chunkFile("repo-42", "src/SampleService.java", source);

        assertTrue(chunks.size() >= 2, "Expected multiple chunks across Java declarations");
        assertValidMetadataAndBounds(chunks, "repo-42", "src/SampleService.java", "java", 19);

        assertTrue(chunks.stream().anyMatch(c -> "alphaMethod".equals(c.getMetadata().get(RagSettings.METADATA_SYMBOL_NAME))));
        Document betaChunk = chunks.stream()
                .filter(c -> "betaMethod".equals(c.getMetadata().get(RagSettings.METADATA_SYMBOL_NAME)))
                .findFirst()
                .orElseThrow();

        // Javadoc + @Deprecated should stay attached to betaMethod (starts at line 10, not line 14).
        assertEquals(10, betaChunk.getMetadata().get(RagSettings.METADATA_START_LINE));
        assertTrue(betaChunk.getText().contains("// File: src/SampleService.java (lines 10-"));
        assertTrue(betaChunk.getText().contains("| betaMethod)"));
        assertTrue(betaChunk.getText().contains("betaMethod"));
    }

    @Test
    void detectsTypeScriptAndPythonSymbols() {
        String tsSource = """
                export interface UserConfig {
                    theme: string;
                }

                export const loadConfig = async (id: string) => {
                    return { id, theme: "dark" };
                };
                """;
        String pySource = """
                class Worker:
                    def run_task(self, payload):
                        return payload
                """;

        CodeChunker chunker = new CodeChunker(100, fileFilter);

        List<Document> tsChunks = chunker.chunkFile("r1", "src/config.ts", tsSource);
        assertValidMetadataAndBounds(tsChunks, "r1", "src/config.ts", "ts", 7);
        assertTrue(tsChunks.stream().anyMatch(c -> "loadConfig".equals(c.getMetadata().get(RagSettings.METADATA_SYMBOL_NAME))));

        List<Document> pyChunks = chunker.chunkFile("r1", "worker.py", pySource);
        assertValidMetadataAndBounds(pyChunks, "r1", "worker.py", "py", 3);
        assertTrue(pyChunks.stream().anyMatch(c -> "Worker".equals(c.getMetadata().get(RagSettings.METADATA_SYMBOL_NAME))));
    }

    @Test
    void normalizesCrLfLineEndings() {
        String crlf = "line one\r\nline two\r\nline three\r\n";
        CodeChunker chunker = new CodeChunker(2400, fileFilter);

        List<Document> chunks = chunker.chunkFile("r1", "notes.txt", crlf);
        assertEquals(1, chunks.size());

        Document doc = chunks.get(0);
        assertEquals(1, doc.getMetadata().get(RagSettings.METADATA_START_LINE));
        assertEquals(3, doc.getMetadata().get(RagSettings.METADATA_END_LINE));
        assertFalse(doc.getText().contains("\r"));
    }

    @Test
    void splitsOversizedGenericFileWithOverlapAndBoundedLines() {
        StringBuilder sb = new StringBuilder();
        for (int i = 1; i <= 25; i++) {
            sb.append("entry_line_").append(i).append(" = value_for_testing_chunk_overlap\n");
        }

        CodeChunker chunker = new CodeChunker(200, fileFilter);
        List<Document> chunks = chunker.chunkFile("r-sql", "schema.json", sb.toString());

        assertTrue(chunks.size() >= 3);
        assertValidMetadataAndBounds(chunks, "r-sql", "schema.json", "json", 25);

        int firstEnd = (Integer) chunks.get(0).getMetadata().get(RagSettings.METADATA_END_LINE);
        int secondStart = (Integer) chunks.get(1).getMetadata().get(RagSettings.METADATA_START_LINE);
        assertTrue(secondStart <= firstEnd, "Expected overlapping lines between adjacent split windows");
    }

    @Test
    void splitsOversizedSingleLineWhilePreservingExactLineNumber() {
        String longLine = "a".repeat(350);
        String source = "header\n" + longLine + "\nfooter\n";

        CodeChunker chunker = new CodeChunker(120, fileFilter);
        List<Document> chunks = chunker.chunkFile("r-min", "bundle.js", source);

        assertValidMetadataAndBounds(chunks, "r-min", "bundle.js", "js", 3);
        List<Document> line2Chunks = chunks.stream()
                .filter(c -> Integer.valueOf(2).equals(c.getMetadata().get(RagSettings.METADATA_START_LINE))
                        && Integer.valueOf(2).equals(c.getMetadata().get(RagSettings.METADATA_END_LINE)))
                .toList();
        assertEquals(3, line2Chunks.size(), "350-char line with chunkSize 120 should produce 3 slices on line 2");
    }

    private static void assertValidMetadataAndBounds(
            List<Document> chunks,
            String expectedRepoId,
            String expectedFilePath,
            String expectedLanguage,
            int totalLines) {
        assertFalse(chunks.isEmpty());
        for (int i = 0; i < chunks.size(); i++) {
            Document chunk = chunks.get(i);
            var meta = chunk.getMetadata();

            assertEquals(expectedRepoId, meta.get(RagSettings.METADATA_REPO_ID));
            assertEquals(expectedFilePath, meta.get(RagSettings.METADATA_FILE_PATH));
            assertEquals(expectedLanguage, meta.get(RagSettings.METADATA_LANGUAGE));
            assertEquals(i, meta.get(RagSettings.METADATA_CHUNK_INDEX));

            Integer startLine = (Integer) meta.get(RagSettings.METADATA_START_LINE);
            Integer endLine = (Integer) meta.get(RagSettings.METADATA_END_LINE);
            assertNotNull(startLine);
            assertNotNull(endLine);
            assertTrue(startLine >= 1, "startLine must be >= 1");
            assertTrue(startLine <= endLine, "startLine must be <= endLine");
            assertTrue(endLine <= totalLines, "endLine must be <= totalLines (" + totalLines + ")");
        }
    }
}
