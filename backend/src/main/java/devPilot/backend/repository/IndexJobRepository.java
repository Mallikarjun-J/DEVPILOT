package devPilot.backend.repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

import devPilot.backend.entity.IndexJob;
import devPilot.backend.entity.IndexJobStatus;

public interface IndexJobRepository extends JpaRepository<IndexJob, UUID> {
    List<IndexJob> findByStatus(IndexJobStatus status);

    Optional<IndexJob> findTopByRepositoryIdOrderByStartedAtDesc(UUID repositoryId);
}
