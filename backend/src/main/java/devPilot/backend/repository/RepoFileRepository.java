package devPilot.backend.repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.transaction.annotation.Transactional;

import devPilot.backend.entity.RepoFile;

public interface RepoFileRepository extends JpaRepository<RepoFile, UUID> {
    List<RepoFile> findByRepositoryId(UUID repositoryId);

    Optional<RepoFile> findByRepositoryIdAndFilePath(UUID repositoryId, String filePath);

    @Transactional
    void deleteByRepositoryId(UUID repositoryId);

    @Transactional
    void deleteByRepositoryIdAndFilePath(UUID repositoryId, String filePath);
}
