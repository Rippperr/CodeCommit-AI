package com.codecommitai.indexing.service;

import com.codecommitai.codechunk.service.FilePublication;
import com.codecommitai.exception.ResourceNotFoundException;
import com.codecommitai.github.service.GitHubService;
import com.codecommitai.indexing.entity.IndexingJob;
import com.codecommitai.indexing.repository.IndexingJobRepository;
import com.codecommitai.repository.entity.Repository;
import com.codecommitai.repository.repository.RepositoryRepository;
import com.codecommitai.repositoryfile.service.RepositoryFileContentService;
import com.codecommitai.repositoryfile.service.RepositoryFileService;
import com.codecommitai.repositoryfile.entity.RepositoryFile;
import com.codecommitai.security.source.SensitiveSourcePolicy;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.LinkedHashMap;
import java.util.UUID;

@Service
public class IndexingService {

    public static final String STATUS_PENDING = "PENDING";
    public static final String STATUS_RUNNING = "RUNNING";
    public static final String STATUS_COMPLETED = "COMPLETED";
    public static final String STATUS_FAILED = "FAILED";

    private final RepositoryRepository repositoryRepository;
    private final IndexingJobRepository indexingJobRepository;
    private final RepositoryFileService repositoryFileService;
    private final RepositoryFileContentService contentService;
    private final FilePublication publication;
    private final IndexingJobStateService jobStateService;
    private final GitHubService github;

    public IndexingService(RepositoryRepository repositoryRepository, IndexingJobRepository indexingJobRepository,
                           RepositoryFileService repositoryFileService, RepositoryFileContentService contentService,
                           FilePublication publication, IndexingJobStateService jobStateService, GitHubService github) {
        this.repositoryRepository = repositoryRepository;
        this.indexingJobRepository = indexingJobRepository;
        this.repositoryFileService = repositoryFileService;
        this.contentService = contentService;
        this.publication = publication;
        this.jobStateService = jobStateService;
        this.github = github;
    }

    @Transactional
    public IndexingJob startIndexing(UUID repositoryId) {

        Repository repository =
                repositoryRepository.findById(repositoryId)
                        .orElseThrow(() ->
                                new IllegalArgumentException(
                                        "Repository not found: " + repositoryId
                                )
                        );

        IndexingJob job = new IndexingJob();

        job.setRepository(repository);
        job.setStatus(STATUS_PENDING);
        job.setTotalFiles(0);
        job.setProcessedFiles(0);
        job.setTotalChunks(0);
        job.setProcessedChunks(0);

        return indexingJobRepository.save(job);
    }

    public IndexingJob executeIndexing(UUID jobId) {
        return executeClaimed(jobId, jobStateService.claim(jobId), null);
    }

    /** Internal execution for an already-authorized user job. Does not consult the request context. */
    public IndexingJob executePublicIndexing(UUID jobId, UUID repositoryId) {
        var repository = repositoryRepository.findById(repositoryId)
                .orElseThrow(() -> new ResourceNotFoundException("Repository not found"));
        return executeClaimed(jobId, jobStateService.claim(jobId, repositoryId), repository);
    }

    private IndexingJob executeClaimed(UUID jobId, RepositoryWriter.Ticket ticket, Repository publicSource) {
        try {
            var changes = publicSource == null ? repositoryFileService.discoverFilesWithChanges(ticket.repositoryId())
                    : repositoryFileService.discoverPublicFilesWithChanges(publicSource);
            var changed = new ArrayList<>(changes.newFiles());
            changed.addAll(changes.modifiedFiles());
            jobStateService.updateFileProgress(jobId, changes.totalFiles());

            // Confirm every required blob before publishing changes or calculating destructive effects.
            var sources = new LinkedHashMap<RepositoryFile, String>();
            var removed = new ArrayList<>(changes.deletedFiles());
            for (var file : changed) {
                if (!SensitiveSourcePolicy.allowedPath(file.getPath())) {
                    if (file.getId() != null) removed.add(file);
                    continue;
                }
                var source = publicSource == null ? contentService.download(file.getRepository(), file.getPendingGithubSha())
                        : contentService.downloadPublic(publicSource, file.getPendingGithubSha());
                if (SensitiveSourcePolicy.safeSource(file.getPath(), source)) {
                    sources.put(file, source);
                } else if (file.getId() != null) {
                    removed.add(file);
                }
            }
            // Recheck visibility and identity after acquiring the tree and blobs, before publication or deletion.
            if (publicSource != null) github.requirePublicSource(publicSource);
            int count = 0;
            for (var source : sources.entrySet()) {
                var file = source.getKey();
                var prepared = publication.prepare(file, source.getValue(), file.getPendingGithubSha());
                count += publication.publish(ticket, prepared);
            }
            publication.deleteMissing(ticket, removed);
            return jobStateService.markCompleted(ticket, jobId, changes.totalFiles(), sources.size(), count);
        } catch (Exception exception) {

            jobStateService.markFailed(jobId);

            throw exception;
        }
    }

    @Transactional(readOnly = true)
    public IndexingJob getJob(UUID jobId) {

        return indexingJobRepository.findById(jobId)
                .orElseThrow(() ->
                        new IllegalArgumentException(
                                "Indexing job not found: " + jobId
                        )
                );
    }

    @Transactional(readOnly = true)
    public List<IndexingJob> getRepositoryJobs(
            UUID repositoryId
    ) {

        return indexingJobRepository
                .findAllByRepositoryIdOrderByCreatedAtDesc(
                        repositoryId
                );
    }
}
