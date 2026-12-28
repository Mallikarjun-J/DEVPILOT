package devPilot.backend.dto;

public record RepoFileSnippetResponse(
        String filePath,
        String language,
        String branch,
        String content,
        int totalLines,
        Integer startLine,
        Integer endLine,
        String htmlUrl) {
}
