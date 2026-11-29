package com.codecommitai.repository.service;

import com.codecommitai.auth.security.CurrentUser;
import com.codecommitai.exception.ResourceNotFoundException;
import com.codecommitai.repository.entity.Repository;
import com.codecommitai.repository.repository.RepositoryRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

@Service
@Transactional(readOnly = true)
public class RepositoryOwnershipService {

    private final CurrentUser currentUser;
    private final RepositoryRepository repositories;

    public RepositoryOwnershipService(CurrentUser currentUser, RepositoryRepository repositories) {
        this.currentUser = currentUser;
        this.repositories = repositories;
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
}
