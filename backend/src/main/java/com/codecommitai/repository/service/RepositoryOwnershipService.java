package com.codecommitai.repository.service;

import com.codecommitai.auth.security.CurrentUser;
import com.codecommitai.codechunk.repository.CodeChunkRepository;
import com.codecommitai.exception.ResourceNotFoundException;
import com.codecommitai.indexing.entity.IndexingJob;
import com.codecommitai.indexing.repository.IndexingJobRepository;
import com.codecommitai.repository.entity.Repository;
import com.codecommitai.repository.repository.RepositoryRepository;
import com.codecommitai.repositoryfile.entity.RepositoryFile;
import com.codecommitai.repositoryfile.repository.RepositoryFileRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

@Service
@Transactional(readOnly = true)
public class RepositoryOwnershipService {

    private final CurrentUser currentUser;
    private final RepositoryRepository repositories;
    private final RepositoryFileRepository files;
    private final CodeChunkRepository chunks;
    private final IndexingJobRepository jobs;

    public RepositoryOwnershipService(CurrentUser currentUser, RepositoryRepository repositories,
                                      RepositoryFileRepository files, CodeChunkRepository chunks,
                                      IndexingJobRepository jobs) {
        this.currentUser = currentUser;
        this.repositories = repositories;
        this.files = files;
        this.chunks = chunks;
        this.jobs = jobs;
    }

    public Repository requireOwnedRepository(UUID repositoryId) {
        return repositories.findByIdAndOwnerUserId(repositoryId, currentUser.requireUserId())
                .orElseThrow(() -> new ResourceNotFoundException("Repository not found"));
    }

    public Repository requireOwnedRepositoryByFullName(String fullName) {
        return repositories.findByFullNameAndOwnerUserId(fullName, currentUser.requireUserId())
                .orElseThrow(() -> new ResourceNotFoundException("Repository not found"));
    }

    public List<Repository> findOwnedRepositories() {
        return repositories.findAllByOwnerUserId(currentUser.requireUserId());
    }

    public RepositoryFile requireOwnedFile(UUID fileId) {
        return files.findOwnedFile(fileId, currentUser.requireUserId())
                .orElseThrow(() -> new ResourceNotFoundException("Repository file not found"));
    }

    public UUID requireOwnedChunkRepositoryId(UUID chunkId) {
        return chunks.findOwnedChunkRepositoryId(chunkId, currentUser.requireUserId())
                .orElseThrow(() -> new ResourceNotFoundException("Code chunk not found"));
    }

    public IndexingJob requireOwnedJob(UUID jobId) {
        return jobs.findOwnedJob(jobId, currentUser.requireUserId())
                .orElseThrow(() -> new ResourceNotFoundException("Indexing job not found"));
    }
}
