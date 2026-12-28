package devPilot.backend.services.indexing;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import devPilot.backend.entity.RepoFile;

/**
 * Pure SHA-diff calculator comparing a remote Git tree against persisted {@link RepoFile} rows.
 */
final class RepoFileDiff {

    private RepoFileDiff() {
    }

    static DiffResult compute(List<RemoteBlob> remoteBlobs, List<RepoFile> existingFiles) {
        Map<String, RepoFile> existingByPath = new HashMap<>();
        if (existingFiles != null) {
            for (RepoFile file : existingFiles) {
                if (file != null && file.getFilePath() != null) {
                    existingByPath.put(file.getFilePath(), file);
                }
            }
        }

        Map<String, RemoteBlob> remoteByPath = new LinkedHashMap<>();
        if (remoteBlobs != null) {
            for (RemoteBlob blob : remoteBlobs) {
                if (blob != null && blob.path() != null && !blob.path().isBlank()) {
                    remoteByPath.put(blob.path(), blob);
                }
            }
        }

        List<RemoteBlob> toAdd = new ArrayList<>();
        List<RemoteBlob> toModify = new ArrayList<>();
        List<RemoteBlob> unchanged = new ArrayList<>();

        for (RemoteBlob blob : remoteByPath.values()) {
            RepoFile existing = existingByPath.remove(blob.path());
            if (existing == null) {
                toAdd.add(blob);
            } else if (hasMatchingSha(existing.getBlobSha(), blob.sha())) {
                unchanged.add(blob);
            } else {
                toModify.add(blob);
            }
        }

        List<RepoFile> toDelete = new ArrayList<>(existingByPath.values());
        return new DiffResult(toAdd, toModify, unchanged, toDelete);
    }

    private static boolean hasMatchingSha(String storedSha, String remoteSha) {
        return storedSha != null
                && !storedSha.isBlank()
                && remoteSha != null
                && !remoteSha.isBlank()
                && storedSha.equals(remoteSha);
    }

    record RemoteBlob(String path, String sha) {
    }

    record DiffResult(
            List<RemoteBlob> toAdd,
            List<RemoteBlob> toModify,
            List<RemoteBlob> unchanged,
            List<RepoFile> toDelete) {
    }
}
