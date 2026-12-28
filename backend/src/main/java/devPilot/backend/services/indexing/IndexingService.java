package devPilot.backend.services.indexing;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.ai.vectorstore.filter.FilterExpressionBuilder;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import devPilot.backend.entity.IndexJob;
import devPilot.backend.entity.IndexJobStatus;
import devPilot.backend.entity.IndexStatus;
import devPilot.backend.entity.RepoFile;
import devPilot.backend.entity.Repository;
import devPilot.backend.exceptions.BadRequestException;
import devPilot.backend.exceptions.NotFoundException;
import devPilot.backend.repository.IndexJobRepository;
import devPilot.backend.repository.RepoFileRepository;
import devPilot.backend.repository.RepositoryRepository;
import devPilot.backend.services.UserService;
import devPilot.backend.services.ai.RagMetrics;
import devPilot.backend.services.ai.RagSettings;
import devPilot.backend.services.github.GitHubRateLimiter;
import devPilot.backend.services.github.GithubApiClient;
import devPilot.backend.services.indexing.RepoFileDiff.DiffResult;
import devPilot.backend.services.indexing.RepoFileDiff.RemoteBlob;
import io.micrometer.core.instrument.MeterRegistry;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Service
@RequiredArgsConstructor
@Slf4j
public class IndexingService {

    private static final int VECTOR_BATCH_SIZE = 12;
    private static final int PROGRESS_EVERY_N_FILES = 5;
    private static final long BACKOFF_SLICE_MS = 250L;
    private static final long INITIAL_BACKOFF_MS = 3000L;
    private static final long POST_BATCH_PAUSE_MS = 600L;
    private static final int MAX_EMBED_ATTEMPTS = 6;

    private final RepositoryRepository repositoryRepository;
    private final RepoFileRepository repoFileRepository;
    private final IndexJobRepository indexJobRepository;
    private final UserService userService;
    private final GithubApiClient gitHubApiClient;
    private final CodeFileFilter fileFilter;
    private final CodeChunker codeChunker;
    private final GitHubRateLimiter rateLimiter;
    private final VectorStore vectorStore;
    private final MeterRegistry meterRegistry;

    @Value("${app.indexing.max-file-bytes:102400}")
    private long maxFileBytes;

    @Transactional
    public Repository startIndexing(UUID repoId, UUID userId) {
        Repository repo = repositoryRepository.findByIdAndUserId(repoId, userId)
                .orElseThrow(() -> new NotFoundException("Repository not found"));

        if (repo.getIndexStatus() == IndexStatus.INDEXING) {
            throw new BadRequestException("Repository is already being indexed");
        }

        IndexJob job = indexJobRepository.save(IndexJob.builder()
                .repositoryId(repoId)
                .userId(userId)
                .status(IndexJobStatus.RUNNING)
                .startedAt(Instant.now())
                .build());

        repo.setActiveJobId(job.getId());
        repo.setIndexStatus(IndexStatus.INDEXING);
        repo.setFilesProcessed(0);
        repo.setFilesTotal(0);
        repo.setFilesSkipped(0);
        repo.setErrorMessage(null);
        repo.setUpdatedAt(Instant.now());
        return repositoryRepository.save(repo);
    }

    @Transactional
    public Repository cancelIndexing(UUID repoId, UUID userId) {
        Repository repo = repositoryRepository.findByIdAndUserId(repoId, userId)
                .orElseThrow(() -> new NotFoundException("Repository not found"));

        UUID activeJobId = repo.getActiveJobId();
        if (activeJobId != null) {
            indexJobRepository.findById(activeJobId).ifPresent(job -> {
                if (job.getStatus() == IndexJobStatus.RUNNING) {
                    job.setStatus(IndexJobStatus.CANCELLED);
                    job.setFinishedAt(Instant.now());
                    indexJobRepository.save(job);
                }
            });
        }

        repo.setActiveJobId(null);
        repo.setIndexStatus(IndexStatus.PENDING);
        repo.setFilesProcessed(0);
        repo.setFilesTotal(0);
        repo.setFilesSkipped(0);
        repo.setChunkCount(0);
        repo.setErrorMessage(null);
        repo.setUpdatedAt(Instant.now());
        Repository saved = repositoryRepository.save(repo);

        repoFileRepository.deleteByRepositoryId(repoId);
        deleteExistingVectors(repoId.toString());

        log.info("Indexing cancelled for repository {} (job={}) by user {}", repo.getFullName(), activeJobId, userId);
        return saved;
    }

    @EventListener(ApplicationReadyEvent.class)
    @Transactional
    public void resetStuckIndexingOnStartup() {
        Instant now = Instant.now();
        List<IndexJob> runningJobs = indexJobRepository.findByStatus(IndexJobStatus.RUNNING);
        for (IndexJob job : runningJobs) {
            job.setStatus(IndexJobStatus.FAILED);
            job.setErrorMessage("Interrupted by server restart");
            job.setFinishedAt(now);
            indexJobRepository.save(job);
        }

        List<Repository> stuck = repositoryRepository.findAll().stream()
                .filter(r -> r.getIndexStatus() == IndexStatus.INDEXING)
                .toList();
        for (Repository r : stuck) {
            r.setActiveJobId(null);
            r.setIndexStatus(IndexStatus.PENDING);
            r.setErrorMessage(null);
            r.setFilesProcessed(0);
            r.setFilesTotal(0);
            r.setFilesSkipped(0);
            r.setUpdatedAt(now);
            repositoryRepository.save(r);
            log.info("Reset stuck indexing repository {} to PENDING on startup (repo_files preserved for incremental resume)",
                    r.getFullName());
        }
    }

    @Async("indexingExecutor")
    public void indexAsync(UUID repoId, UUID userId, UUID jobId) {
        try {
            doIndex(repoId, userId, jobId);
        } catch (Exception ex) {
            log.error("Indexing failed for repo {} (job={})", repoId, jobId, ex);
            markFailed(repoId, jobId, ex.getMessage());
        }
    }

    void doIndex(UUID repoId, UUID userId, UUID jobId) {
        if (!isActiveJob(repoId, jobId)) {
            log.info("Skipping stale index job {} before start for repo {}", jobId, repoId);
            return;
        }

        Repository repo = repositoryRepository.findById(repoId)
                .orElseThrow(() -> new NotFoundException("Repository not found"));
        String token = userService.decryptAccessToken(userService.requiredById(userId));

        Map<String, Object> tree = gitHubApiClient.getRepoTree(
                token, repo.getOwner(), repo.getName(), repo.getDefaultBranch());
        List<RemoteBlob> remoteBlobs = listIndexableBlobs(tree);

        if (!isActiveJob(repoId, jobId)) {
            return;
        }

        List<RepoFile> existingFiles = repoFileRepository.findByRepositoryId(repoId);
        if (existingFiles.isEmpty()) {
            // Upgrade legacy repos (indexed before repo_files existed) without leaving ghost chunks.
            deleteExistingVectors(repoId.toString());
        }

        DiffResult diff = RepoFileDiff.compute(remoteBlobs, existingFiles);
        Map<String, RepoFile> existingByPath = new HashMap<>();
        for (RepoFile file : existingFiles) {
            existingByPath.put(file.getFilePath(), file);
        }

        int totalFiles = remoteBlobs.size();
        int unchangedChunks = diff.unchanged().stream()
                .mapToInt(blob -> existingByPath.get(blob.path()).getChunkCount())
                .sum();
        int processed = diff.unchanged().size();
        int skipped = 0;
        int totalChunks = unchangedChunks;
        int chunksWritten = 0;

        updateProgress(repoId, jobId, totalFiles, processed, skipped, totalChunks, chunksWritten);

        for (RepoFile deleted : diff.toDelete()) {
            if (!isActiveJob(repoId, jobId)) {
                return;
            }
            deleteVectorsForFile(repoId.toString(), deleted.getFilePath());
            repoFileRepository.deleteByRepositoryIdAndFilePath(repoId, deleted.getFilePath());
        }

        List<SyncTarget> targets = new ArrayList<>(diff.toAdd().size() + diff.toModify().size());
        for (RemoteBlob added : diff.toAdd()) {
            targets.add(new SyncTarget(added, false));
        }
        for (RemoteBlob modified : diff.toModify()) {
            targets.add(new SyncTarget(modified, true));
        }

        List<Document> batchChunks = new ArrayList<>();
        List<PendingFile> batchFiles = new ArrayList<>();

        for (int i = 0; i < targets.size(); i++) {
            if (!isActiveJob(repoId, jobId)) {
                log.info("Fenced out stale index job {} for repo {}", jobId, repoId);
                return;
            }

            SyncTarget target = targets.get(i);
            String path = target.blob().path();
            try {
                String content = gitHubApiClient.getFileContent(
                        token, repo.getOwner(), repo.getName(), path);
                List<Document> chunks = codeChunker.chunkFile(repoId.toString(), path, content);
                batchChunks.addAll(chunks);
                batchFiles.add(new PendingFile(path, target.blob().sha(), chunks.size(), target.modified()));

                if (batchChunks.size() >= VECTOR_BATCH_SIZE) {
                    int written = countChunks(batchFiles);
                    if (!commitBatch(repoId, jobId, batchChunks, batchFiles)) {
                        return;
                    }
                    totalChunks += written;
                    chunksWritten += written;
                    batchChunks.clear();
                    batchFiles.clear();
                }
            } catch (Exception ex) {
                skipped++;
                meterRegistry.counter(RagMetrics.INDEXING_FILES_SKIPPED).increment();
                log.warn("Skipping file {} in {} (job={}): {}", path, repo.getFullName(), jobId, ex.getMessage());
            }

            processed++;
            if ((i + 1) % PROGRESS_EVERY_N_FILES == 0 || i + 1 == targets.size()) {
                updateProgress(repoId, jobId, totalFiles, processed, skipped, totalChunks, chunksWritten);
            }
            rateLimiter.pause();
        }

        if (!batchChunks.isEmpty() || !batchFiles.isEmpty()) {
            int written = countChunks(batchFiles);
            if (!commitBatch(repoId, jobId, batchChunks, batchFiles)) {
                return;
            }
            totalChunks += written;
            chunksWritten += written;
        }

        markReady(repoId, jobId, totalFiles, processed, skipped, totalChunks, chunksWritten, repo.getFullName(),
                diff.unchanged().size(), diff.toAdd().size(), diff.toModify().size(), diff.toDelete().size());
    }

    private boolean commitBatch(
            UUID repoId,
            UUID jobId,
            List<Document> batchChunks,
            List<PendingFile> batchFiles) {
        if (!isActiveJob(repoId, jobId)) {
            return false;
        }

        for (PendingFile pf : batchFiles) {
            if (pf.modified()) {
                deleteVectorsForFile(repoId.toString(), pf.path());
            }
        }

        if (!batchChunks.isEmpty() && !addWithRetry(repoId, jobId, batchChunks)) {
            return false;
        }

        if (!isActiveJob(repoId, jobId)) {
            log.info("Job {} lost fence after embedding batch for repo {}; skipping metadata commit", jobId, repoId);
            return false;
        }

        Instant now = Instant.now();
        for (PendingFile pf : batchFiles) {
            if (pf.sha() == null || pf.sha().isBlank()) {
                continue;
            }
            RepoFile record = repoFileRepository.findByRepositoryIdAndFilePath(repoId, pf.path())
                    .orElseGet(() -> RepoFile.builder()
                            .repositoryId(repoId)
                            .filePath(pf.path())
                            .build());
            record.setBlobSha(pf.sha());
            record.setChunkCount(pf.chunkCount());
            record.setIndexedAt(now);
            repoFileRepository.save(record);
        }
        return true;
    }

    private boolean addWithRetry(UUID repoId, UUID jobId, List<Document> documents) {
        long waitMs = INITIAL_BACKOFF_MS;
        for (int attempt = 1; attempt <= MAX_EMBED_ATTEMPTS; attempt++) {
            if (!isActiveJob(repoId, jobId)) {
                return false;
            }
            try {
                vectorStore.add(documents);
                return sleepInterruptibly(repoId, jobId, POST_BATCH_PAUSE_MS);
            } catch (Exception ex) {
                if (!isActiveJob(repoId, jobId)) {
                    return false;
                }
                String msg = ex.getMessage() != null ? ex.getMessage().toLowerCase() : "";
                boolean isQuota = msg.contains("429") || msg.contains("quota") || msg.contains("resource_exhausted");
                if (isQuota && attempt < MAX_EMBED_ATTEMPTS) {
                    meterRegistry.counter(RagMetrics.EMBEDDING_RATE_LIMIT_RETRIES).increment();
                    log.warn("Gemini embedding rate limit hit (job={}, attempt {}/{}). Backing off {}ms...",
                            jobId, attempt, MAX_EMBED_ATTEMPTS, waitMs);
                    if (!sleepInterruptibly(repoId, jobId, waitMs)) {
                        return false;
                    }
                    waitMs *= 2;
                } else {
                    throw ex instanceof RuntimeException re ? re : new RuntimeException(ex);
                }
            }
        }
        return false;
    }

    private boolean sleepInterruptibly(UUID repoId, UUID jobId, long totalWaitMs) {
        long remaining = totalWaitMs;
        while (remaining > 0) {
            if (!isActiveJob(repoId, jobId)) {
                return false;
            }
            long slice = Math.min(BACKOFF_SLICE_MS, remaining);
            try {
                sleep(slice);
            } catch (InterruptedException ie) {
                Thread.currentThread().interrupt();
                return false;
            }
            remaining -= slice;
        }
        return isActiveJob(repoId, jobId);
    }

    void sleep(long millis) throws InterruptedException {
        Thread.sleep(millis);
    }

    boolean isActiveJob(UUID repoId, UUID jobId) {
        if (repoId == null || jobId == null) {
            return false;
        }
        boolean repoMatches = repositoryRepository.findById(repoId)
                .map(repo -> jobId.equals(repo.getActiveJobId()) && repo.getIndexStatus() == IndexStatus.INDEXING)
                .orElse(false);
        if (!repoMatches) {
            return false;
        }
        return indexJobRepository.findById(jobId)
                .map(job -> job.getStatus() == IndexJobStatus.RUNNING)
                .orElse(false);
    }

    @SuppressWarnings("unchecked")
    private List<RemoteBlob> listIndexableBlobs(Map<String, Object> tree) {
        if (tree == null || tree.get("tree") == null) {
            return List.of();
        }

        List<Map<String, Object>> entries = (List<Map<String, Object>>) tree.get("tree");
        return entries.stream()
                .filter(entry -> "blob".equals(String.valueOf(entry.get("type"))))
                .filter(entry -> {
                    String path = String.valueOf(entry.get("path"));
                    long size = entry.get("size") instanceof Number n ? n.longValue() : 0L;
                    return fileFilter.isEligible(path, size, maxFileBytes);
                })
                .map(entry -> new RemoteBlob(
                        String.valueOf(entry.get("path")),
                        entry.get("sha") != null ? String.valueOf(entry.get("sha")) : null))
                .toList();
    }

    private void deleteExistingVectors(String repoId) {
        try {
            var filter = new FilterExpressionBuilder().eq(RagSettings.METADATA_REPO_ID, repoId).build();
            vectorStore.delete(filter);
        } catch (Exception ex) {
            log.warn("Could not delete existing vectors for repo {}: {}", repoId, ex.getMessage());
        }
    }

    private void deleteVectorsForFile(String repoId, String filePath) {
        try {
            var builder = new FilterExpressionBuilder();
            var filter = builder.and(
                    builder.eq(RagSettings.METADATA_REPO_ID, repoId),
                    builder.eq(RagSettings.METADATA_FILE_PATH, filePath)).build();
            vectorStore.delete(filter);
        } catch (Exception ex) {
            log.warn("Could not delete vectors for {} in repo {}: {}", filePath, repoId, ex.getMessage());
        }
    }

    private void updateProgress(
            UUID repoId,
            UUID jobId,
            int total,
            int processed,
            int skipped,
            int totalChunks,
            int chunksWritten) {
        if (!isActiveJob(repoId, jobId)) {
            return;
        }
        repositoryRepository.findById(repoId).ifPresent(repo -> {
            if (!jobId.equals(repo.getActiveJobId())) {
                return;
            }
            repo.setFilesTotal(total);
            repo.setFilesProcessed(processed);
            repo.setFilesSkipped(skipped);
            repo.setChunkCount(totalChunks);
            repo.setUpdatedAt(Instant.now());
            repositoryRepository.save(repo);
        });
        indexJobRepository.findById(jobId).ifPresent(job -> {
            if (job.getStatus() != IndexJobStatus.RUNNING) {
                return;
            }
            job.setFilesTotal(total);
            job.setFilesProcessed(processed);
            job.setFilesSkipped(skipped);
            job.setChunksWritten(chunksWritten);
            indexJobRepository.save(job);
        });
    }

    private void markReady(
            UUID repoId,
            UUID jobId,
            int totalFiles,
            int processedFiles,
            int skippedFiles,
            int totalChunks,
            int chunksWritten,
            String fullName,
            int unchangedCount,
            int addedCount,
            int modifiedCount,
            int deletedCount) {
        if (!isActiveJob(repoId, jobId)) {
            log.info("Skipping markReady for fenced-out job {} on repo {}", jobId, repoId);
            return;
        }
        Instant now = Instant.now();
        indexJobRepository.findById(jobId).ifPresent(job -> {
            if (job.getStatus() != IndexJobStatus.RUNNING) {
                return;
            }
            job.setStatus(IndexJobStatus.COMPLETED);
            job.setFilesTotal(totalFiles);
            job.setFilesProcessed(processedFiles);
            job.setFilesSkipped(skippedFiles);
            job.setChunksWritten(chunksWritten);
            job.setFinishedAt(now);
            indexJobRepository.save(job);
        });
        repositoryRepository.findById(repoId).ifPresent(repo -> {
            if (!jobId.equals(repo.getActiveJobId())) {
                return;
            }
            repo.setActiveJobId(null);
            repo.setIndexStatus(IndexStatus.READY);
            repo.setFilesTotal(totalFiles);
            repo.setFilesProcessed(processedFiles);
            repo.setFilesSkipped(skippedFiles);
            repo.setChunkCount(totalChunks);
            repo.setIndexedAt(now);
            repo.setErrorMessage(null);
            repo.setUpdatedAt(now);
            repositoryRepository.save(repo);
        });
        log.info(
                "Indexed {} (job={}): total={} unchanged={} added={} modified={} deleted={} skipped={} chunksWritten={} totalChunks={}",
                fullName, jobId, totalFiles, unchangedCount, addedCount, modifiedCount, deletedCount, skippedFiles,
                chunksWritten, totalChunks);
    }

    private void markFailed(UUID repoId, UUID jobId, String message) {
        if (!isActiveJob(repoId, jobId)) {
            log.info("Ignoring failure for fenced-out job {} on repo {}", jobId, repoId);
            return;
        }
        Instant now = Instant.now();
        String trimmed = message != null && message.length() > 2000
                ? message.substring(0, 2000)
                : message;

        indexJobRepository.findById(jobId).ifPresent(job -> {
            if (job.getStatus() != IndexJobStatus.RUNNING) {
                return;
            }
            job.setStatus(IndexJobStatus.FAILED);
            job.setErrorMessage(trimmed);
            job.setFinishedAt(now);
            indexJobRepository.save(job);
        });
        repositoryRepository.findById(repoId).ifPresent(repo -> {
            if (!jobId.equals(repo.getActiveJobId())) {
                return;
            }
            repo.setActiveJobId(null);
            repo.setIndexStatus(IndexStatus.FAILED);
            repo.setErrorMessage(trimmed);
            repo.setUpdatedAt(now);
            repositoryRepository.save(repo);
        });
    }

    private static int countChunks(List<PendingFile> batchFiles) {
        int sum = 0;
        for (PendingFile pf : batchFiles) {
            sum += pf.chunkCount();
        }
        return sum;
    }

    private record SyncTarget(RemoteBlob blob, boolean modified) {
    }

    private record PendingFile(String path, String sha, int chunkCount, boolean modified) {
    }
}
