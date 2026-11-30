package com.codecommitai.repository.service;

import com.codecommitai.github.service.GitHubService;
import com.codecommitai.repository.entity.Repository;
import org.springframework.stereotype.Service;

import java.util.UUID;

/** Checks current public visibility before user-facing operations consume stored source. */
@Service
public class PublicRepositoryAccess {
    private final RepositoryOwnershipService ownership;
    private final GitHubService github;

    public PublicRepositoryAccess(RepositoryOwnershipService ownership, GitHubService github) {
        this.ownership = ownership;
        this.github = github;
    }

    public Repository require(UUID repositoryId) {
        var repository = ownership.requireOwnedRepository(repositoryId);
        verify(repository);
        return repository;
    }

    void verify(Repository ownedRepository) {
        github.requirePublicSource(ownedRepository);
    }
}
