package devPilot.backend.services.ai;

public final class RagSettings {
    /** Final number of fused code chunks passed to the model per question. */
    public static final int TOP_K_CHUNKS = 8;

    /** Number of candidates fetched from each retrieval branch (dense + lexical) before RRF fusion. */
    public static final int CANDIDATE_TOP_K = 20;

    /** Reciprocal Rank Fusion smoothing constant. */
    public static final int RRF_K = 60;

    /** Max time (ms) to keep an SSE stream open while the model is responding. */
    public static final long STREAM_TIMEOUT_MS = 180_000L;

    /** Max number of prior messages included in multi-turn chat prompts. */
    public static final int HISTORY_MAX_MESSAGES = 12;

    /** Max total characters of prior conversation history included in a prompt. */
    public static final int HISTORY_MAX_CHARS = 6_000;

    /** Max character length for auto-generated chat session titles. */
    public static final int MAX_SESSION_TITLE_LENGTH = 60;

    /** Metadata keys stored on each embedded document (must match {@link devPilot.backend.services.indexing.CodeChunker}). */
    public static final String METADATA_REPO_ID = "repoId";
    public static final String METADATA_FILE_PATH = "filePath";
    public static final String METADATA_LANGUAGE = "language";
    public static final String METADATA_CHUNK_INDEX = "chunkIndex";
    public static final String METADATA_START_LINE = "startLine";
    public static final String METADATA_END_LINE = "endLine";
    public static final String METADATA_SYMBOL_NAME = "symbolName";

    private RagSettings() {
    }
}
