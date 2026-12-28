package devPilot.backend.services;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import devPilot.backend.dto.IndexStatusResponse;
import devPilot.backend.dto.RepoFileSnippetResponse;
import devPilot.backend.dto.RepositoryResponse;
import devPilot.backend.entity.Repository;
import devPilot.backend.entity.User;
import devPilot.backend.exceptions.BadRequestException;
import devPilot.backend.exceptions.NotFoundException;
import devPilot.backend.repository.RepositoryRepository;
import devPilot.backend.services.github.GithubApiClient;
import devPilot.backend.services.indexing.CodeFileFilter;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class RepoService {
    private static final int MAX_SNIPPET_CHARS = 200_000;

    private final RepositoryRepository repositoryRepository;
    private final UserService userService;
    private final GithubApiClient gitHubApiClient;
    private final CodeFileFilter codeFileFilter;

    @Transactional
    public List<RepositoryResponse> syncAndListRepos(UUID userId) {
        User user = userService.requiredById(userId);
        String token = userService.decryptAccessToken(user);
        List<Map<String, Object>> remoteRepos = gitHubApiClient.listUserRepos(token);

        List<Repository> saved = new ArrayList<>();

          for (Map<String, Object> remote : remoteRepos) {
            Long githubRepoId = toLong(remote.get("id"));
            Repository repo = repositoryRepository
                    .findByUserIdAndGithubRepoId(userId, githubRepoId)
                    .orElseGet(Repository::new);

            String fullName = String.valueOf(remote.get("full_name"));
            String[] parts = fullName.split("/", 2);

            repo.setUserId(userId);
            repo.setGithubRepoId(githubRepoId);
            repo.setOwner(parts.length > 0 ? parts[0] : String.valueOf(remote.get("owner")));
            repo.setName(parts.length > 1 ? parts[1] : String.valueOf(remote.get("name")));
            repo.setFullName(fullName);
            repo.setPrivate(Boolean.TRUE.equals(remote.get("private")));
            repo.setDefaultBranch(remote.get("default_branch") != null
                    ? String.valueOf(remote.get("default_branch"))
                    : "main");
            repo.setLanguage(remote.get("language") != null ? String.valueOf(remote.get("language")) : null);
            repo.setHtmlUrl(remote.get("html_url") != null ? String.valueOf(remote.get("html_url")) : null);
            repo.setDescription(remote.get("description") != null ? String.valueOf(remote.get("description")) : null);
            repo.setUpdatedAt(Instant.now());
            if (repo.getOwner() == null || repo.getOwner().isBlank()) {
                Object ownerObj = remote.get("owner");
                if (ownerObj instanceof Map<?, ?> ownerMap && ownerMap.get("login") != null) {
                    repo.setOwner(String.valueOf(ownerMap.get("login")));
                }
            }
            saved.add(repositoryRepository.save(repo));
        }
    
         return saved.stream()
                .sorted((a, b) -> a.getFullName().compareToIgnoreCase(b.getFullName()))
                .map(this::toResponse)
                .toList();
    }

    
    @Transactional(readOnly = true)
    public List<RepositoryResponse> listStored(UUID userId) {
        return repositoryRepository.findByUserIdOrderByFullNameAsc(userId).stream()
                .map(this::toResponse)
                .toList();
    }
    
    @Transactional(readOnly = true)
    public Repository requireOwned(UUID repoId, UUID userId) {
        return repositoryRepository.findByIdAndUserId(repoId, userId)
                .orElseThrow(() -> new NotFoundException("Repository not found"));
    }

    
    @Transactional(readOnly = true)
    public IndexStatusResponse status(UUID repoId, UUID userId) {
        Repository repo = requireOwned(repoId, userId);
        return new IndexStatusResponse(
                repo.getId(),
                repo.getIndexStatus(),
                repo.getFilesTotal(),
                repo.getFilesProcessed(),
                repo.getFilesSkipped(),
                repo.getChunkCount(),
                repo.getIndexedAt(),
                repo.getErrorMessage());
    }

    @Transactional(readOnly = true)
    public RepoFileSnippetResponse getFileSnippet(
            UUID repoId,
            UUID userId,
            String rawPath,
            Integer startLine,
            Integer endLine) {
        Repository repo = requireOwned(repoId, userId);
        String safePath = sanitizeRelativePath(rawPath);
        String token = userService.decryptAccessToken(userService.requiredById(userId));
        String content = gitHubApiClient.getFileContent(token, repo.getOwner(), repo.getName(), safePath);
        if (content == null) {
            throw new NotFoundException("File not found in repository");
        }

        String normalized = content.replace("\r\n", "\n").replace('\r', '\n');
        if (normalized.length() > MAX_SNIPPET_CHARS) {
            normalized = normalized.substring(0, MAX_SNIPPET_CHARS);
        }

        int totalLines = countLines(normalized);
        Integer clampedStart = null;
        Integer clampedEnd = null;
        if (startLine != null && totalLines > 0) {
            clampedStart = Math.max(1, Math.min(totalLines, startLine));
            int requestedEnd = endLine != null ? endLine : clampedStart;
            clampedEnd = Math.max(clampedStart, Math.min(totalLines, requestedEnd));
        }

        String anchor = clampedStart != null
                ? "#L" + clampedStart + (clampedEnd != null && !clampedEnd.equals(clampedStart) ? "-L" + clampedEnd : "")
                : "";
        String htmlUrl = "https://github.com/" + repo.getFullName() + "/blob/" + repo.getDefaultBranch()
                + "/" + safePath + anchor;

        return new RepoFileSnippetResponse(
                safePath,
                codeFileFilter.detectLanguage(safePath),
                repo.getDefaultBranch(),
                normalized,
                totalLines,
                clampedStart,
                clampedEnd,
                htmlUrl);
    }

    static String sanitizeRelativePath(String rawPath) {
        if (rawPath == null || rawPath.isBlank()) {
            throw new BadRequestException("File path is required");
        }
        String trimmed = rawPath.trim();
        if (trimmed.indexOf('\0') >= 0 || trimmed.contains("\\") || trimmed.startsWith("/") || trimmed.contains(":")) {
            throw new BadRequestException("Invalid file path");
        }
        String[] segments = trimmed.split("/");
        for (String segment : segments) {
            if (segment.isEmpty() || ".".equals(segment) || "..".equals(segment) || ".git".equalsIgnoreCase(segment)) {
                throw new BadRequestException("Invalid file path");
            }
        }
        return trimmed;
    }

    private static int countLines(String normalized) {
        if (normalized.isEmpty()) {
            return 0;
        }
        String[] raw = normalized.split("\n", -1);
        if (raw.length > 1 && raw[raw.length - 1].isEmpty()) {
            return raw.length - 1;
        }
        return raw.length;
    }

     public RepositoryResponse toResponse(Repository repo) {
        return new RepositoryResponse(
                repo.getId(),
                repo.getGithubRepoId(),
                repo.getOwner(),
                repo.getName(),
                repo.getFullName(),
                repo.isPrivate(),
                repo.getDefaultBranch(),
                repo.getLanguage(),
                repo.getHtmlUrl(),
                repo.getDescription(),
                repo.getIndexStatus(),
                repo.getIndexedAt(),
                repo.getChunkCount(),
                repo.getFilesTotal(),
                repo.getFilesProcessed(),
                repo.getFilesSkipped(),
                repo.getErrorMessage());
    }

    private static Long toLong(Object value) {
        if (value instanceof Number number) {
            return number.longValue();
        }
        return Long.parseLong(String.valueOf(value));
    }
}
