package devPilot.backend.services.indexing;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import devPilot.backend.entity.RepoFile;
import devPilot.backend.services.indexing.RepoFileDiff.DiffResult;
import devPilot.backend.services.indexing.RepoFileDiff.RemoteBlob;

class RepoFileDiffTest {

    @Test
    void classifiesAddedModifiedUnchangedAndDeletedFiles() {
        UUID repoId = UUID.randomUUID();
        List<RepoFile> existing = List.of(
                file(repoId, "src/Unchanged.java", "sha-same", 3),
                file(repoId, "src/Modified.java", "sha-old", 2),
                file(repoId, "src/Deleted.java", "sha-gone", 4));
        List<RemoteBlob> remote = List.of(
                new RemoteBlob("src/Unchanged.java", "sha-same"),
                new RemoteBlob("src/Modified.java", "sha-new"),
                new RemoteBlob("src/Added.java", "sha-added"));

        DiffResult diff = RepoFileDiff.compute(remote, existing);

        assertEquals(List.of("src/Added.java"), diff.toAdd().stream().map(RemoteBlob::path).toList());
        assertEquals(List.of("src/Modified.java"), diff.toModify().stream().map(RemoteBlob::path).toList());
        assertEquals(List.of("src/Unchanged.java"), diff.unchanged().stream().map(RemoteBlob::path).toList());
        assertEquals(List.of("src/Deleted.java"), diff.toDelete().stream().map(RepoFile::getFilePath).toList());
    }

    @Test
    void treatsMissingOrBlankShaAsModified() {
        UUID repoId = UUID.randomUUID();
        List<RepoFile> existing = List.of(
                file(repoId, "a.java", "", 1),
                file(repoId, "b.java", "sha-1", 1));
        List<RemoteBlob> remote = List.of(
                new RemoteBlob("a.java", ""),
                new RemoteBlob("b.java", null));

        DiffResult diff = RepoFileDiff.compute(remote, existing);

        assertTrue(diff.unchanged().isEmpty());
        assertEquals(2, diff.toModify().size());
    }

    @Test
    void handlesEmptyAndNullInputsCleanly() {
        DiffResult empty = RepoFileDiff.compute(null, null);

        assertTrue(empty.toAdd().isEmpty());
        assertTrue(empty.toModify().isEmpty());
        assertTrue(empty.unchanged().isEmpty());
        assertTrue(empty.toDelete().isEmpty());
    }

    private static RepoFile file(UUID repoId, String path, String sha, int chunks) {
        return RepoFile.builder()
                .repositoryId(repoId)
                .filePath(path)
                .blobSha(sha)
                .chunkCount(chunks)
                .build();
    }
}
