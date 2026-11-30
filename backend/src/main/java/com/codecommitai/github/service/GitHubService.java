package com.codecommitai.github.service;

import com.codecommitai.auth.security.CurrentUser;
import com.codecommitai.exception.ResourceNotFoundException;
import com.codecommitai.github.client.GitHubClient;
import com.codecommitai.github.dto.GitHubBlobResponse;
import com.codecommitai.github.dto.GitHubContentResponse;
import com.codecommitai.github.dto.GitHubRepositoryResponse;
import com.codecommitai.github.dto.GitHubTreeResponse;
import com.codecommitai.github.dto.ImportRepositoryRequest;
import com.codecommitai.repository.dto.CreateRepositoryRequest;
import com.codecommitai.repository.dto.RepositoryResponse;
import com.codecommitai.repository.entity.Repository;
import com.codecommitai.repository.service.RepositoryOwnershipService;
import com.codecommitai.repository.service.RepositoryService;
import org.springframework.stereotype.Service;

@Service
public class GitHubService {

    private final GitHubClient gitHubClient;
    private final RepositoryService repositoryService;
    private final CurrentUser currentUser;
    private final RepositoryOwnershipService ownership;

    public GitHubService(
            GitHubClient gitHubClient,
            RepositoryService repositoryService,
            CurrentUser currentUser,
            RepositoryOwnershipService ownership
    ) {
        this.gitHubClient = gitHubClient;
        this.repositoryService = repositoryService;
        this.currentUser = currentUser;
        this.ownership = ownership;
    }

    public GitHubRepositoryResponse getRepository(
            String owner,
            String repositoryName
    ) {
        return requirePublicSource(requireOwnedGitHubRepository(owner, repositoryName));
    }

    private Repository requireOwnedGitHubRepository(String owner, String repositoryName) {
        var repository = ownership.requireOwnedRepositoryByFullName(owner + "/" + repositoryName);
        if (!owner.equals(repository.getOwner())
                || !repositoryName.equals(repository.getName())) {
            throw new ResourceNotFoundException("Repository not found");
        }
        return repository;
    }

    public GitHubRepositoryResponse requirePublicSource(Repository repository) {
        if (repository.isPrivateRepository()) {
            throw new ResourceNotFoundException("Repository not found");
        }
        // Ownership does not verify user-supplied GitHub metadata or current upstream visibility.
        var upstream = gitHubClient.getRepository(repository.getOwner(), repository.getName());
        String expectedFullName = repository.getOwner() + "/" + repository.getName();
        if (upstream == null || upstream.privateRepository() || !repository.getGithubId().equals(upstream.id())
                || !expectedFullName.equalsIgnoreCase(upstream.fullName())) {
            throw new ResourceNotFoundException("Repository not found");
        }
        return upstream;
    }

    public RepositoryResponse importRepository(
            ImportRepositoryRequest request
    ) {
        currentUser.requireUserId();
        GitHubRepositoryResponse githubRepository =
                gitHubClient.getRepository(
                        request.owner(),
                        request.repositoryName()
                );

        CreateRepositoryRequest repositoryRequest =
                new CreateRepositoryRequest(
                        githubRepository.id(),
                        githubRepository.owner().login(),
                        githubRepository.name(),
                        githubRepository.fullName(),
                        githubRepository.defaultBranch(),
                        githubRepository.description(),
                        githubRepository.htmlUrl(),
                        githubRepository.privateRepository()
                );

        return repositoryService.create(repositoryRequest);
    }

    public GitHubContentResponse[] getContents(
            String owner,
            String repositoryName,
            String path
    ) {
        var repository = requireOwnedGitHubRepository(owner, repositoryName);
        requirePublicSource(repository);
        var contents = gitHubClient.getContents(owner, repositoryName, path);
        requirePublicSource(repository);
        return contents;
    }

    public GitHubTreeResponse getOwnedRepositoryTree(String owner, String repositoryName, String branch) {
        var repository = requireOwnedGitHubRepository(owner, repositoryName);
        requirePublicSource(repository);
        var tree = gitHubClient.getPublicRepositoryTree(owner, repositoryName, branch);
        requirePublicSource(repository);
        return tree;
    }

    /** Caller has verified ownership and public source identity. Neither call uses shared credentials. */
    public GitHubTreeResponse getPublicRepositoryTree(Repository repository, String branch) {
        return gitHubClient.getPublicRepositoryTree(repository.getOwner(), repository.getName(), branch);
    }

    public GitHubBlobResponse getPublicBlob(Repository repository, String sha) {
        return gitHubClient.getPublicBlob(repository.getOwner(), repository.getName(), sha);
    }

    /** Trusted indexing path. User-facing callers use getOwnedRepositoryTree. */
    public GitHubTreeResponse getRepositoryTree(
            String owner,
            String repositoryName,
            String branch
    ) {
        return gitHubClient.getRepositoryTree(
                owner,
                repositoryName,
                branch
        );
    }

    public GitHubBlobResponse getBlob(
            String owner,
            String repositoryName,
            String fileSha
    ) {
        return gitHubClient.getBlob(
                owner,
                repositoryName,
                fileSha
        );
    }
}
