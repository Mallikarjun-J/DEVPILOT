package devPilot.backend.services.indexing;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.ai.vectorstore.filter.Filter;
import org.springframework.test.util.ReflectionTestUtils;

import devPilot.backend.entity.IndexJob;
import devPilot.backend.entity.IndexJobStatus;
import devPilot.backend.entity.IndexStatus;
import devPilot.backend.entity.RepoFile;
import devPilot.backend.entity.Repository;
import devPilot.backend.entity.User;
import devPilot.backend.repository.IndexJobRepository;
import devPilot.backend.repository.RepoFileRepository;
import devPilot.backend.repository.RepositoryRepository;
import devPilot.backend.services.UserService;
import devPilot.backend.services.ai.RagMetrics;
import devPilot.backend.services.github.GitHubRateLimiter;
import devPilot.backend.services.github.GithubApiClient;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;

@ExtendWith(MockitoExtension.class)
class IndexingServiceTest {

    @Mock
    private RepositoryRepository repositoryRepository;

    @Mock
    private RepoFileRepository repoFileRepository;

    @Mock
    private IndexJobRepository indexJobRepository;

    @Mock
    private UserService userService;

    @Mock
    private GithubApiClient gitHubApiClient;

    @Mock
    private CodeChunker codeChunker;

    @Mock
    private GitHubRateLimiter rateLimiter;

    @Mock
    private VectorStore vectorStore;

    private SimpleMeterRegistry meterRegistry;
    private IndexingService indexingService;
    private Runnable onSleepHook;

    @BeforeEach
    void setUp() {
        onSleepHook = () -> {};
        meterRegistry = new SimpleMeterRegistry();
        CodeFileFilter fileFilter = new CodeFileFilter();
        indexingService = new IndexingService(
                repositoryRepository,
                repoFileRepository,
                indexJobRepository,
                userService,
                gitHubApiClient,
                fileFilter,
                codeChunker,
                rateLimiter,
                vectorStore,
                meterRegistry) {
            @Override
            void sleep(long millis) {
                onSleepHook.run();
            }
        };
        ReflectionTestUtils.setField(indexingService, "maxFileBytes", 102400L);
    }

    @Test
    void unchangedRepositoryMakesZeroFileFetchesAndZeroEmbeddingWrites() {
        UUID repoId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        UUID jobId = UUID.randomUUID();
        Repository repo = activeRepo(repoId, jobId);
        IndexJob job = runningJob(jobId, repoId, userId);

        when(repositoryRepository.findById(repoId)).thenReturn(Optional.of(repo));
        when(indexJobRepository.findById(jobId)).thenReturn(Optional.of(job));
        when(userService.requiredById(userId)).thenReturn(User.builder().id(userId).build());
        when(userService.decryptAccessToken(any())).thenReturn("gh-token");
        when(gitHubApiClient.getRepoTree("gh-token", "acme", "devpilot", "main")).thenReturn(Map.of(
                "tree", List.of(
                        Map.of("type", "blob", "path", "src/App.java", "sha", "sha-1", "size", 200))));
        when(repoFileRepository.findByRepositoryId(repoId)).thenReturn(List.of(
                RepoFile.builder()
                        .repositoryId(repoId)
                        .filePath("src/App.java")
                        .blobSha("sha-1")
                        .chunkCount(5)
                        .build()));

        indexingService.doIndex(repoId, userId, jobId);

        verify(gitHubApiClient, never()).getFileContent(anyString(), anyString(), anyString(), anyString());
        verifyNoInteractions(vectorStore);
        assertEquals(IndexStatus.READY, repo.getIndexStatus());
        assertEquals(5, repo.getChunkCount());
        assertEquals(1, repo.getFilesProcessed());
        assertEquals(0, repo.getFilesSkipped());
        assertNull(repo.getActiveJobId());
        assertEquals(IndexJobStatus.COMPLETED, job.getStatus());
        assertEquals(0, job.getChunksWritten());
    }

    @Test
    void incrementalSyncOnlyEmbedsModifiedFileAndRemovesDeletedFile() {
        UUID repoId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        UUID jobId = UUID.randomUUID();
        Repository repo = activeRepo(repoId, jobId);
        IndexJob job = runningJob(jobId, repoId, userId);

        RepoFile modifiedRow = RepoFile.builder()
                .repositoryId(repoId)
                .filePath("src/Changed.java")
                .blobSha("sha-old")
                .chunkCount(2)
                .build();

        when(repositoryRepository.findById(repoId)).thenReturn(Optional.of(repo));
        when(indexJobRepository.findById(jobId)).thenReturn(Optional.of(job));
        when(userService.requiredById(userId)).thenReturn(User.builder().id(userId).build());
        when(userService.decryptAccessToken(any())).thenReturn("gh-token");
        when(gitHubApiClient.getRepoTree("gh-token", "acme", "devpilot", "main")).thenReturn(Map.of(
                "tree", List.of(
                        Map.of("type", "blob", "path", "src/Same.java", "sha", "sha-same", "size", 100),
                        Map.of("type", "blob", "path", "src/Changed.java", "sha", "sha-new", "size", 120))));
        when(repoFileRepository.findByRepositoryId(repoId)).thenReturn(List.of(
                RepoFile.builder().repositoryId(repoId).filePath("src/Same.java").blobSha("sha-same").chunkCount(4).build(),
                modifiedRow,
                RepoFile.builder().repositoryId(repoId).filePath("src/Removed.java").blobSha("sha-gone").chunkCount(3).build()));
        when(gitHubApiClient.getFileContent("gh-token", "acme", "devpilot", "src/Changed.java"))
                .thenReturn("class Changed {}");
        when(codeChunker.chunkFile(repoId.toString(), "src/Changed.java", "class Changed {}"))
                .thenReturn(List.of(new Document("doc-1", "class Changed {}", Map.of())));
        when(repoFileRepository.findByRepositoryIdAndFilePath(repoId, "src/Changed.java"))
                .thenReturn(Optional.of(modifiedRow));

        indexingService.doIndex(repoId, userId, jobId);

        verify(gitHubApiClient, times(1)).getFileContent("gh-token", "acme", "devpilot", "src/Changed.java");
        verify(gitHubApiClient, never()).getFileContent("gh-token", "acme", "devpilot", "src/Same.java");
        // Deleted once for Removed.java + once for old vectors of Changed.java
        verify(vectorStore, times(2)).delete(any(Filter.Expression.class));
        verify(repoFileRepository).deleteByRepositoryIdAndFilePath(repoId, "src/Removed.java");
        verify(vectorStore, times(1)).add(anyList());
        assertEquals("sha-new", modifiedRow.getBlobSha());
        assertEquals(1, modifiedRow.getChunkCount());
        assertEquals(5, repo.getChunkCount()); // 4 unchanged + 1 rewritten
        assertEquals(1, job.getChunksWritten());
        assertEquals(IndexStatus.READY, repo.getIndexStatus());
    }

    @Test
    void fencedOutStaleJobDoesNotMutateNewerRun() {
        UUID repoId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        UUID staleJobId = UUID.randomUUID();
        UUID activeJobId = UUID.randomUUID();
        Repository repo = activeRepo(repoId, activeJobId);

        when(repositoryRepository.findById(repoId)).thenReturn(Optional.of(repo));

        indexingService.doIndex(repoId, userId, staleJobId);

        verifyNoInteractions(gitHubApiClient, vectorStore, repoFileRepository, indexJobRepository);
        assertEquals(activeJobId, repo.getActiveJobId());
        assertEquals(IndexStatus.INDEXING, repo.getIndexStatus());
    }

    @Test
    void staleJobCancelledDuringRateLimitBackoffExitsWithoutOverwritingNewJob() {
        UUID repoId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        UUID job1Id = UUID.randomUUID();
        UUID job2Id = UUID.randomUUID();
        Repository repo = activeRepo(repoId, job1Id);
        IndexJob job1 = runningJob(job1Id, repoId, userId);

        when(repositoryRepository.findById(repoId)).thenReturn(Optional.of(repo));
        when(indexJobRepository.findById(job1Id)).thenReturn(Optional.of(job1));
        when(userService.requiredById(userId)).thenReturn(User.builder().id(userId).build());
        when(userService.decryptAccessToken(any())).thenReturn("gh-token");
        when(gitHubApiClient.getRepoTree("gh-token", "acme", "devpilot", "main")).thenReturn(Map.of(
                "tree", List.of(
                        Map.of("type", "blob", "path", "src/A.java", "sha", "sha-a", "size", 100))));
        when(repoFileRepository.findByRepositoryId(repoId)).thenReturn(List.of());
        when(gitHubApiClient.getFileContent("gh-token", "acme", "devpilot", "src/A.java"))
                .thenReturn("class A {}");
        when(codeChunker.chunkFile(repoId.toString(), "src/A.java", "class A {}"))
                .thenReturn(List.of(new Document("doc-a", "class A {}", Map.of())));

        doAnswer(inv -> {
            throw new RuntimeException("429 RESOURCE_EXHAUSTED quota exceeded");
        }).when(vectorStore).add(anyList());

        // Simulate cancel + immediate restart while job1 is sleeping in 429 backoff.
        onSleepHook = () -> {
            job1.setStatus(IndexJobStatus.CANCELLED);
            repo.setActiveJobId(job2Id);
            repo.setIndexStatus(IndexStatus.INDEXING);
        };

        indexingService.doIndex(repoId, userId, job1Id);

        // Must exit after first retry sleep without a second vectorStore.add, repo_files write, or status hijack.
        verify(vectorStore, times(1)).add(anyList());
        verify(repoFileRepository, never()).save(any(RepoFile.class));
        assertEquals(job2Id, repo.getActiveJobId());
        assertEquals(IndexStatus.INDEXING, repo.getIndexStatus());
        assertEquals(IndexJobStatus.CANCELLED, job1.getStatus());
        assertEquals(1.0, meterRegistry.counter(RagMetrics.EMBEDDING_RATE_LIMIT_RETRIES).count(), 1e-9);
    }

    @Test
    void recordsSkippedFilesWithoutPersistingThemToRepoFiles() {
        UUID repoId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        UUID jobId = UUID.randomUUID();
        Repository repo = activeRepo(repoId, jobId);
        IndexJob job = runningJob(jobId, repoId, userId);

        when(repositoryRepository.findById(repoId)).thenReturn(Optional.of(repo));
        when(indexJobRepository.findById(jobId)).thenReturn(Optional.of(job));
        when(userService.requiredById(userId)).thenReturn(User.builder().id(userId).build());
        when(userService.decryptAccessToken(any())).thenReturn("gh-token");
        when(gitHubApiClient.getRepoTree("gh-token", "acme", "devpilot", "main")).thenReturn(Map.of(
                "tree", List.of(
                        Map.of("type", "blob", "path", "src/Broken.java", "sha", "sha-broken", "size", 100),
                        Map.of("type", "blob", "path", "src/Good.java", "sha", "sha-good", "size", 100))));
        when(repoFileRepository.findByRepositoryId(repoId)).thenReturn(List.of());
        when(gitHubApiClient.getFileContent("gh-token", "acme", "devpilot", "src/Broken.java"))
                .thenThrow(new RuntimeException("GitHub 502"));
        when(gitHubApiClient.getFileContent("gh-token", "acme", "devpilot", "src/Good.java"))
                .thenReturn("class Good {}");
        when(codeChunker.chunkFile(repoId.toString(), "src/Good.java", "class Good {}"))
                .thenReturn(List.of(new Document("doc-g", "class Good {}", Map.of())));
        when(repoFileRepository.findByRepositoryIdAndFilePath(repoId, "src/Good.java"))
                .thenReturn(Optional.empty());

        indexingService.doIndex(repoId, userId, jobId);

        ArgumentCaptor<RepoFile> savedCaptor = ArgumentCaptor.forClass(RepoFile.class);
        verify(repoFileRepository, times(1)).save(savedCaptor.capture());
        assertEquals("src/Good.java", savedCaptor.getValue().getFilePath());
        assertEquals(IndexStatus.READY, repo.getIndexStatus());
        assertEquals(1, repo.getFilesSkipped());
        assertEquals(1, job.getFilesSkipped());
        assertEquals(2, repo.getFilesProcessed());
        assertEquals(1.0, meterRegistry.counter(RagMetrics.INDEXING_FILES_SKIPPED).count(), 1e-9);
    }

    @Test
    void cancelIndexingMarksJobCancelledAndClearsRepoFilesAndVectors() {
        UUID repoId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        UUID jobId = UUID.randomUUID();
        Repository repo = activeRepo(repoId, jobId);
        IndexJob job = runningJob(jobId, repoId, userId);

        when(repositoryRepository.findByIdAndUserId(repoId, userId)).thenReturn(Optional.of(repo));
        when(indexJobRepository.findById(jobId)).thenReturn(Optional.of(job));
        when(repositoryRepository.save(repo)).thenReturn(repo);

        Repository cancelled = indexingService.cancelIndexing(repoId, userId);

        assertEquals(IndexJobStatus.CANCELLED, job.getStatus());
        assertNull(cancelled.getActiveJobId());
        assertEquals(IndexStatus.PENDING, cancelled.getIndexStatus());
        assertEquals(0, cancelled.getChunkCount());
        verify(repoFileRepository).deleteByRepositoryId(eq(repoId));
        verify(vectorStore).delete(any(Filter.Expression.class));
    }

    private static Repository activeRepo(UUID repoId, UUID activeJobId) {
        return Repository.builder()
                .id(repoId)
                .owner("acme")
                .name("devpilot")
                .fullName("acme/devpilot")
                .defaultBranch("main")
                .indexStatus(IndexStatus.INDEXING)
                .activeJobId(activeJobId)
                .createdAt(Instant.now())
                .updatedAt(Instant.now())
                .build();
    }

    private static IndexJob runningJob(UUID jobId, UUID repoId, UUID userId) {
        return IndexJob.builder()
                .id(jobId)
                .repositoryId(repoId)
                .userId(userId)
                .status(IndexJobStatus.RUNNING)
                .startedAt(Instant.now())
                .build();
    }
}
