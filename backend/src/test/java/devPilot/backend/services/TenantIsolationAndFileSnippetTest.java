package devPilot.backend.services;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import devPilot.backend.dto.RepoFileSnippetResponse;
import devPilot.backend.entity.Repository;
import devPilot.backend.entity.User;
import devPilot.backend.exceptions.BadRequestException;
import devPilot.backend.exceptions.NotFoundException;
import devPilot.backend.repository.RepositoryRepository;
import devPilot.backend.services.github.GithubApiClient;
import devPilot.backend.services.indexing.CodeFileFilter;

@ExtendWith(MockitoExtension.class)
class TenantIsolationAndFileSnippetTest {

    @Mock
    private RepositoryRepository repositoryRepository;

    @Mock
    private UserService userService;

    @Mock
    private GithubApiClient gitHubApiClient;

    private RepoService repoService;

    @BeforeEach
    void setUp() {
        repoService = new RepoService(repositoryRepository, userService, gitHubApiClient, new CodeFileFilter());
    }

    @Test
    void rejectsForeignUsersReadingStatusOrFileSnippets() {
        UUID repoId = UUID.randomUUID();
        UUID userB = UUID.randomUUID();
        when(repositoryRepository.findByIdAndUserId(repoId, userB)).thenReturn(Optional.empty());

        assertThrows(NotFoundException.class, () -> repoService.requireOwned(repoId, userB));
        assertThrows(NotFoundException.class, () -> repoService.status(repoId, userB));
        assertThrows(NotFoundException.class, () -> repoService.getFileSnippet(repoId, userB, "README.md", 1, 5));
        verifyNoInteractions(userService, gitHubApiClient);
    }

    @Test
    void blocksPathTraversalAttempts() {
        assertThrows(BadRequestException.class, () -> RepoService.sanitizeRelativePath("../secrets.env"));
        assertThrows(BadRequestException.class, () -> RepoService.sanitizeRelativePath("src/../../etc/passwd"));
        assertThrows(BadRequestException.class, () -> RepoService.sanitizeRelativePath("/etc/passwd"));
        assertThrows(BadRequestException.class, () -> RepoService.sanitizeRelativePath("C:/Windows/win.ini"));
        assertThrows(BadRequestException.class, () -> RepoService.sanitizeRelativePath("src\\App.java"));
        assertThrows(BadRequestException.class, () -> RepoService.sanitizeRelativePath(".git/config"));
        assertThrows(BadRequestException.class, () -> RepoService.sanitizeRelativePath("src/a\0b.java"));
        assertThrows(BadRequestException.class, () -> RepoService.sanitizeRelativePath("   "));
    }

    @Test
    void returnsNormalizedSnippetWithClampedLinesAndGithubAnchor() {
        UUID repoId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        Repository repo = Repository.builder()
                .id(repoId)
                .userId(userId)
                .owner("acme")
                .name("devpilot")
                .fullName("acme/devpilot")
                .defaultBranch("main")
                .build();
        User user = User.builder().id(userId).build();

        when(repositoryRepository.findByIdAndUserId(repoId, userId)).thenReturn(Optional.of(repo));
        when(userService.requiredById(userId)).thenReturn(user);
        when(userService.decryptAccessToken(user)).thenReturn("gh-token");
        when(gitHubApiClient.getFileContent("gh-token", "acme", "devpilot", "src/App.java"))
                .thenReturn("line1\r\nline2\r\nline3\r\n");

        RepoFileSnippetResponse snippet =
                repoService.getFileSnippet(repoId, userId, "src/App.java", 2, 99);

        assertEquals("src/App.java", snippet.filePath());
        assertEquals("java", snippet.language());
        assertEquals(3, snippet.totalLines());
        assertEquals(2, snippet.startLine());
        assertEquals(3, snippet.endLine());
        assertEquals("https://github.com/acme/devpilot/blob/main/src/App.java#L2-L3", snippet.htmlUrl());
        assertEquals("line1\nline2\nline3\n", snippet.content());
    }
}
