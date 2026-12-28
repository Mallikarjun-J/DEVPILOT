package devPilot.backend.services.ai;

/**
 * Shared Micrometer metric names and tag keys for DevPilot observability.
 */
public final class RagMetrics {

    public static final String RETRIEVAL_DURATION = "devpilot.retrieval.duration";
    public static final String RETRIEVAL_FTS_FALLBACKS = "devpilot.retrieval.fts.fallbacks";
    public static final String CHAT_TTFT = "devpilot.chat.ttft";
    public static final String CHAT_STREAM_OUTCOMES = "devpilot.chat.stream.outcomes";
    public static final String INDEXING_FILES_SKIPPED = "devpilot.indexing.files.skipped";
    public static final String EMBEDDING_RATE_LIMIT_RETRIES = "devpilot.embedding.rate_limit_retries";

    public static final String TAG_MODE = "mode";
    public static final String TAG_OUTCOME = "outcome";

    private RagMetrics() {
    }
}
