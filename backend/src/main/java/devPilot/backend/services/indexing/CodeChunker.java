package devPilot.backend.services.indexing;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.springframework.ai.document.Document;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import devPilot.backend.services.ai.RagSettings;

/**
 * Line-accurate, structure-aware code chunker.
 *
 * <p>Preserves exact 1-indexed {@code startLine}/{@code endLine} metadata and best-effort
 * {@code symbolName} boundaries across common programming languages, falling back to
 * overlapping line windows for oversized blocks or unstructured files.
 */
@Component
public class CodeChunker {

    private static final int DEFAULT_OVERLAP_LINES = 6;
    private static final int MIN_CHUNK_CHARS = 100;
    private static final int MAX_SYMBOL_LENGTH = 80;

    private static final Set<String> CONTROL_KEYWORDS = Set.of(
            "if", "for", "while", "switch", "catch", "synchronized",
            "try", "else", "do", "return", "throw", "new", "super", "this", "assert");

    private static final Pattern JVM_TYPE_PATTERN = Pattern.compile(
            "^\\s*(?:(?:public|protected|private|static|final|abstract|sealed|non-sealed|data|open|internal|override|suspend)\\s+)*(?:class|interface|record|enum|struct|object)\\s+([A-Za-z_][A-Za-z0-9_]*)");

    private static final Pattern JVM_MODIFIER_PREFIX = Pattern.compile(
            "^\\s*(?:public|protected|private|static|final|abstract|synchronized|native|default|override|virtual|async|sealed)\\b");

    private static final Pattern KOTLIN_FUN_PATTERN = Pattern.compile(
            "^\\s*(?:(?:public|protected|private|internal|override|suspend|inline|operator|open|abstract|final)\\s+)*fun\\s+(?:<[^>]+>\\s*)?(?:[A-Za-z0-9_?.]+\\.)?([A-Za-z_][A-Za-z0-9_]*)\\s*\\(");

    private static final Pattern METHOD_NAME_BEFORE_PAREN = Pattern.compile(
            "([A-Za-z_][A-Za-z0-9_]*)\\s*\\(");

    private static final Pattern JS_TYPE_PATTERN = Pattern.compile(
            "^\\s*(?:export\\s+(?:default\\s+)?)?(?:abstract\\s+)?(?:class|interface|type|enum)\\s+([A-Za-z_$][A-Za-z0-9_$]*)");

    private static final Pattern JS_FUNCTION_PATTERN = Pattern.compile(
            "^\\s*(?:export\\s+(?:default\\s+)?)?(?:async\\s+)?function\\*?\\s+([A-Za-z_$][A-Za-z0-9_$]*)\\s*[(<]");

    private static final Pattern JS_CONST_ARROW_PATTERN = Pattern.compile(
            "^\\s*(?:export\\s+)?const\\s+([A-Za-z_$][A-Za-z0-9_$]*)\\s*=\\s*(?:async\\s*)?(?:\\([^)]*\\)|[A-Za-z_$][A-Za-z0-9_$]*)\\s*=>");

    private static final Pattern JS_CONST_FUNC_PATTERN = Pattern.compile(
            "^\\s*(?:export\\s+)?const\\s+([A-Za-z_$][A-Za-z0-9_$]*)\\s*=\\s*(?:async\\s+)?function\\b");

    private static final Pattern PYTHON_DECL_PATTERN = Pattern.compile(
            "^\\s*(?:(?:async\\s+)?def|class)\\s+([A-Za-z_][A-Za-z0-9_]*)\\s*[:(]");

    private static final Pattern GO_FUNC_PATTERN = Pattern.compile(
            "^func\\s+(?:\\([^)]+\\)\\s*)?([A-Za-z_][A-Za-z0-9_]*)\\s*\\(");

    private static final Pattern GO_TYPE_PATTERN = Pattern.compile(
            "^type\\s+([A-Za-z_][A-Za-z0-9_]*)\\s+(?:struct|interface)\\b");

    private static final Pattern RUST_FN_PATTERN = Pattern.compile(
            "^\\s*(?:pub(?:\\([^)]*\\))?\\s+)?(?:async\\s+)?(?:unsafe\\s+)?(?:const\\s+)?fn\\s+([A-Za-z_][A-Za-z0-9_]*)\\s*[(<]");

    private static final Pattern RUST_TYPE_PATTERN = Pattern.compile(
            "^\\s*(?:pub(?:\\([^)]*\\))?\\s+)?(?:struct|enum|trait)\\s+([A-Za-z_][A-Za-z0-9_]*)");

    private static final Pattern RUST_IMPL_PATTERN = Pattern.compile(
            "^\\s*impl(?:<[^>]*>)?\\s+(?:[A-Za-z0-9_:<>]+\\s+for\\s+)?([A-Za-z_][A-Za-z0-9_]*)");

    private static final Pattern RUBY_DECL_PATTERN = Pattern.compile(
            "^\\s*(?:class|module|def)\\s+(?:self\\.)?([A-Za-z_][A-Za-z0-9_!?=]*)");

    private static final Pattern PHP_DECL_PATTERN = Pattern.compile(
            "^\\s*(?:(?:public|protected|private|static|abstract|final)\\s+)*(?:function|class|interface|trait|enum)\\s+([A-Za-z_][A-Za-z0-9_]*)");

    private static final Pattern MARKDOWN_HEADING_PATTERN = Pattern.compile(
            "^#{1,6}\\s+(.+?)\\s*#*$");

    private static final Pattern SQL_DDL_PATTERN = Pattern.compile(
            "(?i)^CREATE\\s+(?:OR\\s+REPLACE\\s+)?(?:TEMP(?:ORARY)?\\s+)?(?:UNIQUE\\s+)?(?:TABLE|INDEX|VIEW|FUNCTION|PROCEDURE|TRIGGER|TYPE|SCHEMA|EXTENSION)\\s+(?:IF\\s+NOT\\s+EXISTS\\s+)?([A-Za-z0-9_.\"]+)");

    private final int maxChunkChars;
    private final CodeFileFilter fileFilter;

    public CodeChunker(
            @Value("${app.indexing.chunk-size:2400}") int chunkSize,
            CodeFileFilter fileFilter) {
        this.maxChunkChars = Math.max(MIN_CHUNK_CHARS, chunkSize);
        this.fileFilter = fileFilter;
    }

    public List<Document> chunkFile(String repoId, String filePath, String content) {
        if (content == null || content.isBlank()) {
            return List.of();
        }

        String language = fileFilter.detectLanguage(filePath);
        String[] lines = splitNormalizedLines(content);
        if (lines.length == 0) {
            return List.of();
        }

        LanguageFamily family = LanguageFamily.from(language);
        List<RawBlock> blocks = segmentBlocks(lines, family);
        List<Document> chunks = new ArrayList<>();

        int pendingStart = -1;
        int pendingEnd = -1;
        String pendingSymbol = null;

        for (RawBlock block : blocks) {
            int[] trimmed = trimBlankEdges(lines, block.startIdx(), block.endIdx());
            if (trimmed == null) {
                continue;
            }
            int blockStart = trimmed[0];
            int blockEnd = trimmed[1];
            int blockChars = sliceCharLength(lines, blockStart, blockEnd);

            if (blockChars > maxChunkChars) {
                if (pendingStart >= 0) {
                    emitChunk(chunks, repoId, filePath, language, lines, pendingStart, pendingEnd, pendingSymbol);
                    pendingStart = -1;
                    pendingEnd = -1;
                    pendingSymbol = null;
                }
                splitOversizedRange(chunks, repoId, filePath, language, lines, blockStart, blockEnd, block.symbolName(), family);
                continue;
            }

            if (pendingStart < 0) {
                pendingStart = blockStart;
                pendingEnd = blockEnd;
                pendingSymbol = block.symbolName();
            } else if (sliceCharLength(lines, pendingStart, blockEnd) <= maxChunkChars) {
                pendingEnd = blockEnd;
                if (pendingSymbol == null) {
                    pendingSymbol = block.symbolName();
                }
            } else {
                emitChunk(chunks, repoId, filePath, language, lines, pendingStart, pendingEnd, pendingSymbol);
                pendingStart = blockStart;
                pendingEnd = blockEnd;
                pendingSymbol = block.symbolName();
            }
        }

        if (pendingStart >= 0) {
            emitChunk(chunks, repoId, filePath, language, lines, pendingStart, pendingEnd, pendingSymbol);
        }

        return chunks;
    }

    private static String[] splitNormalizedLines(String content) {
        String normalized = content.replace("\r\n", "\n").replace('\r', '\n');
        String[] raw = normalized.split("\n", -1);
        if (raw.length > 1 && raw[raw.length - 1].isEmpty()) {
            String[] trimmed = new String[raw.length - 1];
            System.arraycopy(raw, 0, trimmed, 0, trimmed.length);
            return trimmed;
        }
        return raw;
    }

    private static List<RawBlock> segmentBlocks(String[] lines, LanguageFamily family) {
        if (family == LanguageFamily.GENERIC) {
            return List.of(new RawBlock(0, lines.length - 1, null));
        }

        List<RawBlock> blocks = new ArrayList<>();
        int currentStart = 0;
        String currentSymbol = null;
        boolean currentHasContent = false;

        for (int i = 0; i < lines.length; i++) {
            String symbol = detectSymbol(lines[i], family);
            if (symbol != null) {
                int attachedStart = findLeadingAttachmentStart(lines, i, currentStart, family);
                if (currentHasContent && attachedStart > currentStart) {
                    blocks.add(new RawBlock(currentStart, attachedStart - 1, currentSymbol));
                    currentStart = attachedStart;
                }
                currentSymbol = symbol;
            }
            if (!lines[i].isBlank()) {
                currentHasContent = true;
            }
        }

        if (currentStart < lines.length) {
            blocks.add(new RawBlock(currentStart, lines.length - 1, currentSymbol));
        }
        return blocks;
    }

    private static int findLeadingAttachmentStart(
            String[] lines,
            int declIdx,
            int minIdx,
            LanguageFamily family) {
        int cursor = declIdx;
        while (cursor > minIdx) {
            String prev = lines[cursor - 1].trim();
            if (isAttachmentLine(prev, family)) {
                cursor--;
            } else {
                break;
            }
        }
        return cursor;
    }

    private static boolean isAttachmentLine(String trimmed, LanguageFamily family) {
        if (trimmed.isEmpty()) {
            return false;
        }
        if (trimmed.startsWith("@")) {
            return true;
        }
        return switch (family) {
            case PYTHON, RUBY -> trimmed.startsWith("#");
            case SQL -> trimmed.startsWith("--");
            case MARKDOWN -> false;
            default -> trimmed.startsWith("//")
                    || trimmed.startsWith("/*")
                    || trimmed.startsWith("*")
                    || trimmed.endsWith("*/");
        };
    }

    private void splitOversizedRange(
            List<Document> chunks,
            String repoId,
            String filePath,
            String language,
            String[] lines,
            int startIdx,
            int endIdx,
            String initialSymbol,
            LanguageFamily family) {
        int windowStart = startIdx;
        boolean firstWindow = true;

        while (windowStart <= endIdx) {
            if (lines[windowStart].length() > maxChunkChars) {
                String symbol = firstWindow ? initialSymbol : detectSymbol(lines[windowStart], family);
                emitOversizedSingleLine(chunks, repoId, filePath, language, lines[windowStart], windowStart, symbol);
                windowStart++;
                firstWindow = false;
                continue;
            }

            int windowEnd = windowStart;
            int charCount = lines[windowStart].length();

            while (windowEnd + 1 <= endIdx) {
                int nextLineLen = lines[windowEnd + 1].length();
                if (nextLineLen > maxChunkChars) {
                    break;
                }
                int candidateChars = charCount + 1 + nextLineLen;
                if (candidateChars > maxChunkChars) {
                    break;
                }
                windowEnd++;
                charCount = candidateChars;
            }

            int[] trimmed = trimBlankEdges(lines, windowStart, windowEnd);
            if (trimmed != null) {
                String windowSymbol = firstWindow ? initialSymbol : findFirstSymbol(lines, trimmed[0], trimmed[1], family);
                emitChunk(chunks, repoId, filePath, language, lines, trimmed[0], trimmed[1], windowSymbol);
            }

            if (windowEnd >= endIdx) {
                break;
            }

            if (lines[windowEnd + 1].length() > maxChunkChars) {
                windowStart = windowEnd + 1;
            } else {
                int windowLines = windowEnd - windowStart + 1;
                int overlap = Math.min(DEFAULT_OVERLAP_LINES, windowLines / 4);
                windowStart = Math.max(windowStart + 1, windowEnd - overlap + 1);
            }
            firstWindow = false;
        }
    }

    private void emitOversizedSingleLine(
            List<Document> chunks,
            String repoId,
            String filePath,
            String language,
            String line,
            int lineIdx,
            String symbolName) {
        int lineNumber = lineIdx + 1;
        for (int offset = 0; offset < line.length(); offset += maxChunkChars) {
            int sliceEnd = Math.min(line.length(), offset + maxChunkChars);
            String body = line.substring(offset, sliceEnd);
            chunks.add(buildDocument(repoId, filePath, language, chunks.size(), lineNumber, lineNumber, symbolName, body));
        }
    }

    private static void emitChunk(
            List<Document> chunks,
            String repoId,
            String filePath,
            String language,
            String[] lines,
            int startIdx,
            int endIdx,
            String symbolName) {
        StringBuilder body = new StringBuilder();
        for (int i = startIdx; i <= endIdx; i++) {
            if (i > startIdx) {
                body.append('\n');
            }
            body.append(lines[i]);
        }
        int startLine = startIdx + 1;
        int endLine = endIdx + 1;
        chunks.add(buildDocument(repoId, filePath, language, chunks.size(), startLine, endLine, symbolName, body.toString()));
    }

    private static Document buildDocument(
            String repoId,
            String filePath,
            String language,
            int chunkIndex,
            int startLine,
            int endLine,
            String symbolName,
            String body) {
        String header = buildHeader(filePath, startLine, endLine, symbolName);
        Map<String, Object> metadata = new HashMap<>();
        metadata.put(RagSettings.METADATA_REPO_ID, repoId);
        metadata.put(RagSettings.METADATA_FILE_PATH, filePath);
        metadata.put(RagSettings.METADATA_LANGUAGE, language);
        metadata.put(RagSettings.METADATA_CHUNK_INDEX, chunkIndex);
        metadata.put(RagSettings.METADATA_START_LINE, startLine);
        metadata.put(RagSettings.METADATA_END_LINE, endLine);
        if (symbolName != null && !symbolName.isBlank()) {
            metadata.put(RagSettings.METADATA_SYMBOL_NAME, symbolName);
        }
        return new Document(header + body, metadata);
    }

    private static String buildHeader(String filePath, int startLine, int endLine, String symbolName) {
        StringBuilder sb = new StringBuilder("// File: ")
                .append(filePath)
                .append(" (lines ")
                .append(startLine)
                .append('-')
                .append(endLine);
        if (symbolName != null && !symbolName.isBlank()) {
            sb.append(" | ").append(symbolName);
        }
        sb.append(")\n");
        return sb.toString();
    }

    private static int[] trimBlankEdges(String[] lines, int startIdx, int endIdx) {
        int s = startIdx;
        int e = endIdx;
        while (s <= e && lines[s].isBlank()) {
            s++;
        }
        while (e >= s && lines[e].isBlank()) {
            e--;
        }
        return s <= e ? new int[] { s, e } : null;
    }

    private static int sliceCharLength(String[] lines, int startIdx, int endIdx) {
        int length = 0;
        for (int i = startIdx; i <= endIdx; i++) {
            if (i > startIdx) {
                length++;
            }
            length += lines[i].length();
        }
        return length;
    }

    private static String findFirstSymbol(String[] lines, int startIdx, int endIdx, LanguageFamily family) {
        if (family == LanguageFamily.GENERIC) {
            return null;
        }
        for (int i = startIdx; i <= endIdx; i++) {
            String symbol = detectSymbol(lines[i], family);
            if (symbol != null) {
                return symbol;
            }
        }
        return null;
    }

    static String detectSymbol(String line, LanguageFamily family) {
        if (line == null || line.isBlank()) {
            return null;
        }
        String trimmed = line.trim();
        if (trimmed.startsWith("//") || trimmed.startsWith("/*") || trimmed.startsWith("*") || trimmed.startsWith("@")) {
            return null;
        }

        String raw = switch (family) {
            case JVM_LIKE -> detectJvmSymbol(line, trimmed);
            case JS_TS -> firstMatch(line, JS_TYPE_PATTERN, JS_FUNCTION_PATTERN, JS_CONST_ARROW_PATTERN, JS_CONST_FUNC_PATTERN);
            case PYTHON -> firstMatch(line, PYTHON_DECL_PATTERN);
            case GO -> firstMatch(line, GO_FUNC_PATTERN, GO_TYPE_PATTERN);
            case RUST -> firstMatch(line, RUST_FN_PATTERN, RUST_TYPE_PATTERN, RUST_IMPL_PATTERN);
            case RUBY -> firstMatch(line, RUBY_DECL_PATTERN);
            case PHP -> firstMatch(line, PHP_DECL_PATTERN);
            case MARKDOWN -> firstMatch(line, MARKDOWN_HEADING_PATTERN);
            case SQL -> firstMatch(trimmed, SQL_DDL_PATTERN);
            case GENERIC -> null;
        };

        if (raw == null || raw.isBlank()) {
            return null;
        }
        String cleaned = raw.trim();
        return cleaned.length() > MAX_SYMBOL_LENGTH ? cleaned.substring(0, MAX_SYMBOL_LENGTH) : cleaned;
    }

    private static String detectJvmSymbol(String line, String trimmed) {
        String typeName = firstMatch(line, JVM_TYPE_PATTERN);
        if (typeName != null) {
            return typeName;
        }
        String kotlinFun = firstMatch(line, KOTLIN_FUN_PATTERN);
        if (kotlinFun != null) {
            return kotlinFun;
        }
        if (!JVM_MODIFIER_PREFIX.matcher(line).find()) {
            return null;
        }
        int parenIdx = trimmed.indexOf('(');
        if (parenIdx <= 0) {
            return null;
        }
        int eqIdx = trimmed.indexOf('=');
        if (eqIdx >= 0 && eqIdx < parenIdx) {
            return null;
        }
        Matcher matcher = METHOD_NAME_BEFORE_PAREN.matcher(trimmed);
        if (!matcher.find() || matcher.start() >= parenIdx) {
            return null;
        }
        String candidate = matcher.group(1);
        return CONTROL_KEYWORDS.contains(candidate) ? null : candidate;
    }

    private static String firstMatch(String input, Pattern... patterns) {
        for (Pattern pattern : patterns) {
            Matcher matcher = pattern.matcher(input);
            if (matcher.find()) {
                return matcher.group(1);
            }
        }
        return null;
    }

    enum LanguageFamily {
        JVM_LIKE,
        JS_TS,
        PYTHON,
        GO,
        RUST,
        RUBY,
        PHP,
        MARKDOWN,
        SQL,
        GENERIC;

        static LanguageFamily from(String language) {
            if (language == null) {
                return GENERIC;
            }
            return switch (language) {
                case "java", "kt", "kts", "scala", "cs" -> JVM_LIKE;
                case "ts", "tsx", "js", "jsx", "mjs", "cjs", "vue", "svelte" -> JS_TS;
                case "py" -> PYTHON;
                case "go" -> GO;
                case "rs" -> RUST;
                case "rb" -> RUBY;
                case "php" -> PHP;
                case "md", "mdx" -> MARKDOWN;
                case "sql" -> SQL;
                default -> GENERIC;
            };
        }
    }

    private record RawBlock(int startIdx, int endIdx, String symbolName) {
    }
}
