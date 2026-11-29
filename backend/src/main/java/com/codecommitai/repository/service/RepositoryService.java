package com.codecommitai.repository.service;

import com.codecommitai.auth.security.CurrentUser;
import com.codecommitai.exception.DuplicateResourceException;
import com.codecommitai.exception.InvalidRequestException;
import com.codecommitai.repository.dto.CreateRepositoryRequest;
import com.codecommitai.repository.dto.RepositoryResponse;
import com.codecommitai.repository.entity.Repository;
import com.codecommitai.repository.repository.RepositoryRepository;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Set;
import java.util.UUID;

@Service
@Transactional
public class RepositoryService {

    private final RepositoryRepository repositoryRepository;
    private final CurrentUser currentUser;
    private final RepositoryOwnershipService ownership;
    private static final Set<String> GITHUB_UNIQUE_CONSTRAINTS =
            Set.of("repositories_github_id_key", "repositories_full_name_key");

    public RepositoryService(RepositoryRepository repositoryRepository, CurrentUser currentUser,
                             RepositoryOwnershipService ownership) {
        this.repositoryRepository = repositoryRepository;
        this.currentUser = currentUser;
        this.ownership = ownership;
    }

    public RepositoryResponse create(CreateRepositoryRequest request) {

        UUID ownerId = currentUser.requireUserId();
        if (request.privateRepository()) {
            throw new InvalidRequestException("Private GitHub repositories are unsupported");
        }

        Repository repository = new Repository(ownerId);

        repository.setGithubId(request.githubId());
        repository.setOwner(request.owner());
        repository.setName(request.name());
        repository.setFullName(request.fullName());
        repository.setDefaultBranch(request.defaultBranch());
        repository.setDescription(request.description());
        repository.setHtmlUrl(request.htmlUrl());
        repository.setPrivateRepository(request.privateRepository());

        try {
            return toResponse(repositoryRepository.saveAndFlush(repository));
        } catch (DataIntegrityViolationException failure) {
            for (Throwable cause = failure.getCause(); cause != null; cause = cause.getCause()) {
                if (cause instanceof ConstraintViolationException violation
                        && "23505".equals(violation.getSQLState())
                        && violation.getConstraintName() != null
                        && GITHUB_UNIQUE_CONSTRAINTS.contains(violation.getConstraintName())) {
                    throw new DuplicateResourceException("Repository already exists");
                }
            }
            throw failure;
        }
    }

    @Transactional(readOnly = true)
    public List<RepositoryResponse> findAll() {

        return ownership.findOwnedRepositories()
                .stream()
                .map(this::toResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public RepositoryResponse findById(UUID id) {

        return toResponse(ownership.requireOwnedRepository(id));
    }

    private RepositoryResponse toResponse(Repository repository) {

        return new RepositoryResponse(
                repository.getId(),
                repository.getGithubId(),
                repository.getOwner(),
                repository.getName(),
                repository.getFullName(),
                repository.getDefaultBranch(),
                repository.getDescription(),
                repository.getHtmlUrl(),
                repository.isPrivateRepository(),
                repository.getCreatedAt(),
                repository.getUpdatedAt()
        );
    }
}
