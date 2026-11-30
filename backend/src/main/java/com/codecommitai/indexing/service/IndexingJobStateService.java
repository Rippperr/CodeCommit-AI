package com.codecommitai.indexing.service;

import com.codecommitai.exception.DuplicateResourceException;
import com.codecommitai.exception.ResourceNotFoundException;
import com.codecommitai.indexing.entity.IndexingJob;
import com.codecommitai.indexing.repository.IndexingJobRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.UUID;

@Service
public class IndexingJobStateService {

    private final IndexingJobRepository indexingJobRepository;

    private final org.springframework.jdbc.core.JdbcTemplate db;
    private final RepositoryWriter writer;

    public IndexingJobStateService(IndexingJobRepository jobs, org.springframework.jdbc.core.JdbcTemplate db,
                                   RepositoryWriter writer) {
        this.indexingJobRepository = jobs;
        this.db = db;
        this.writer = writer;
    }

    @Transactional
    public RepositoryWriter.Ticket claim(UUID jobId) {
        var ids = db.queryForList("update indexing_jobs set status='RUNNING', started_at=now() " +
                "where id=? and status='PENDING' returning repository_id", UUID.class, jobId);
        if (ids.isEmpty()) throw new IllegalStateException("Job is missing or already claimed");
        return writer.begin(ids.getFirst());
    }

    @Transactional
    public RepositoryWriter.Ticket claim(UUID jobId, UUID repositoryId) {
        var ids = db.queryForList("""
                update indexing_jobs set status='RUNNING', started_at=now()
                where id=? and repository_id=? and status='PENDING' returning repository_id
                """, UUID.class, jobId, repositoryId);
        if (ids.isEmpty()) {
            if (!indexingJobRepository.existsByIdAndRepositoryId(jobId, repositoryId)) {
                throw new ResourceNotFoundException("Indexing job not found");
            }
            throw new DuplicateResourceException("Indexing job cannot be claimed");
        }
        return writer.begin(repositoryId);
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public IndexingJob updateFileProgress(
            UUID jobId,
            int totalFiles
    ) {

        IndexingJob job = findJob(jobId);

        job.setTotalFiles(totalFiles);
        job.setProcessedFiles(0);

        return indexingJobRepository.save(job);
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public IndexingJob markCompleted(
            RepositoryWriter.Ticket ticket,
            UUID jobId,
            int totalFiles,
            int processedFiles,
            int totalChunks
    ) {

        IndexingJob job = findJob(jobId);

        writer.lock(ticket);
        job.setTotalFiles(totalFiles);
        job.setProcessedFiles(processedFiles);
        job.setTotalChunks(totalChunks);
        job.setProcessedChunks(totalChunks);

        job.setStatus(IndexingService.STATUS_COMPLETED);
        job.setCompletedAt(OffsetDateTime.now());
        job.setErrorMessage(null);

        return indexingJobRepository.save(job);
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public IndexingJob markFailed(UUID jobId) {

        IndexingJob job = findJob(jobId);

        job.setStatus(IndexingService.STATUS_FAILED);
        job.setErrorMessage(IndexingJob.FAILURE_MESSAGE);
        job.setCompletedAt(OffsetDateTime.now());

        return indexingJobRepository.save(job);
    }

    private IndexingJob findJob(UUID jobId) {

        return indexingJobRepository.findById(jobId)
                .orElseThrow(() ->
                        new IllegalArgumentException(
                                "Indexing job not found: " + jobId
                        )
                );
    }

}
