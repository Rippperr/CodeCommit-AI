package com.codecommitai.indexing.repository;

import com.codecommitai.indexing.entity.IndexingJob;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface IndexingJobRepository
        extends JpaRepository<IndexingJob, UUID> {

    @Query("select j from IndexingJob j join fetch j.repository r where j.id = :id and r.ownerUserId = :ownerId")
    Optional<IndexingJob> findOwnedJob(UUID id, UUID ownerId);

    boolean existsByIdAndRepositoryId(UUID id, UUID repositoryId);

    List<IndexingJob> findAllByRepositoryIdOrderByCreatedAtDesc(
            UUID repositoryId
    );

    List<IndexingJob> findAllByStatus(
            String status
    );
}
