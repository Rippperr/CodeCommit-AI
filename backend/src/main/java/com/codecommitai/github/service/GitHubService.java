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
        var repository = ownership.requireOwnedRepositoryByFullName(owner + "/" + repositoryName);
        if (repository.isPrivateRepository() || !owner.equals(repository.getOwner())
                || !repositoryName.equals(repository.getName())) {
            throw new ResourceNotFoundException("Repository not found");
        }
        // Local metadata can be user-supplied, and upstream visibility can change.
        var upstream = gitHubClient.getRepository(owner, repositoryName);
        if (upstream == null || upstream.privateRepository() || !repository.getGithubId().equals(upstream.id())) {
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
        getRepository(owner, repositoryName);
        return gitHubClient.getContents(
                owner,
                repositoryName,
                path
        );
    }

    public GitHubTreeResponse getOwnedRepositoryTree(String owner, String repositoryName, String branch) {
        getRepository(owner, repositoryName);
        return gitHubClient.getPublicRepositoryTree(owner, repositoryName, branch);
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
