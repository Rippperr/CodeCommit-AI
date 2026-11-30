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
import com.codecommitai.repositoryfile.service.RepositoryFileContentService;
import com.codecommitai.security.source.SensitiveSourcePolicy;
import org.springframework.stereotype.Service;

import java.util.Arrays;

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
        var metadata = requirePublicSource(repository);
        String requested = path == null ? "" : path;
        if (!requested.isEmpty() && !SensitiveSourcePolicy.allowedHttpPath(requested)) {
            throw new ResourceNotFoundException("Source unavailable");
        }
        String branch = metadata.defaultBranch();
        var tree = readInspectableTree(owner, repositoryName, branch == null ? "main" : branch);
        var entries = Arrays.stream(tree.tree()).filter(GitHubService::safeEntry).toList();
        GitHubContentResponse[] contents;
        var target = entries.stream().filter(entry -> entry.path().equals(requested)).findFirst();
        if (target.isPresent() && target.get().type().equals("blob")) {
            var file = target.get();
            var blob = gitHubClient.getPublicBlob(owner, repositoryName, file.sha());
            SensitiveSourcePolicy.requireSource(file.path(), RepositoryFileContentService.decode(blob, file.sha()));
            contents = new GitHubContentResponse[]{toContent(file)};
        } else {
            if (!requested.isEmpty() && target.isEmpty()) throw new ResourceNotFoundException("Source unavailable");
            String prefix = requested.isEmpty() ? "" : requested + "/";
            contents = entries.stream().filter(entry -> entry.path().startsWith(prefix)
                            && entry.path().length() > prefix.length()
                            && entry.path().indexOf('/', prefix.length()) < 0)
                    .map(GitHubService::toContent).toArray(GitHubContentResponse[]::new);
        }
        requirePublicSource(repository);
        return contents;
    }

    public GitHubTreeResponse getOwnedRepositoryTree(String owner, String repositoryName, String branch) {
        var repository = requireOwnedGitHubRepository(owner, repositoryName);
        requirePublicSource(repository);
        var tree = readInspectableTree(owner, repositoryName, branch);
        var filtered = Arrays.stream(tree.tree()).filter(GitHubService::safeEntry)
                .map(entry -> new GitHubTreeResponse.TreeEntry(entry.path(), entry.mode(), entry.type(),
                        entry.size(), entry.sha(), null))
                .toArray(GitHubTreeResponse.TreeEntry[]::new);
        requirePublicSource(repository);
        return new GitHubTreeResponse(tree.sha(), filtered, false);
    }

    private GitHubTreeResponse readInspectableTree(String owner, String name, String branch) {
        if (!SensitiveSourcePolicy.allowedHttpPath(branch)) throw new ResourceNotFoundException("Source unavailable");
        var tree = gitHubClient.getPublicRepositoryTree(owner, name, branch);
        if (tree == null || tree.tree() == null || !Boolean.FALSE.equals(tree.truncated())
                || !SensitiveSourcePolicy.safeText(tree.sha())) {
            throw new IllegalStateException("GitHub tree could not be inspected");
        }
        return tree;
    }

    private static boolean safeEntry(GitHubTreeResponse.TreeEntry entry) {
        if (entry == null || !SensitiveSourcePolicy.allowedHttpPath(entry.path())
                || !SensitiveSourcePolicy.safeText(entry.sha())) return false;
        return ("tree".equals(entry.type()) && "040000".equals(entry.mode()))
                || ("blob".equals(entry.type()) && ("100644".equals(entry.mode()) || "100755".equals(entry.mode()))
                && entry.size() != null && entry.size() >= 0 && entry.size() <= SensitiveSourcePolicy.MAX_SOURCE_BYTES);
    }

    private static GitHubContentResponse toContent(GitHubTreeResponse.TreeEntry entry) {
        String path = entry.path();
        return new GitHubContentResponse(path.substring(path.lastIndexOf('/') + 1), path, entry.sha(),
                "tree".equals(entry.type()) ? "dir" : "file", entry.size(), null, null);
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
