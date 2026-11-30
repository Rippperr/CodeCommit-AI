package com.codecommitai.github.service;

import com.codecommitai.auth.dto.UserResponse;
import com.codecommitai.auth.enums.Role;
import com.codecommitai.auth.security.BearerAccount;
import com.codecommitai.auth.security.CurrentUser;
import com.codecommitai.exception.InvalidRequestException;
import com.codecommitai.exception.ResourceNotFoundException;
import com.codecommitai.github.client.GitHubClient;
import com.codecommitai.github.dto.GitHubRepositoryResponse;
import com.codecommitai.github.dto.GitHubTreeResponse;
import com.codecommitai.github.dto.ImportRepositoryRequest;
import com.codecommitai.repository.entity.Repository;
import com.codecommitai.repository.repository.RepositoryRepository;
import com.codecommitai.repository.service.RepositoryOwnershipService;
import com.codecommitai.repository.service.RepositoryService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.AuthenticationCredentialsNotFoundException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class GitHubOwnershipTest {

    private final UUID applicationOwner = UUID.randomUUID();
    private final GitHubClient client = mock(GitHubClient.class);
    private final RepositoryRepository repositories = mock(RepositoryRepository.class);
    private final CurrentUser currentUser = new CurrentUser();
    private final RepositoryOwnershipService ownership =
            new RepositoryOwnershipService(currentUser, repositories, null, null, null);
    private final GitHubService github = new GitHubService(client, new RepositoryService(repositories, currentUser, ownership),
            currentUser, ownership);

    @AfterEach
    void clearIdentity() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void authenticatesBeforeImportAndRejectsPrivateRepositoryMetadata() {
        var request = new ImportRepositoryRequest("namespace", "project");
        assertThrows(AuthenticationCredentialsNotFoundException.class, () -> github.importRepository(request));
        verifyNoInteractions(client, repositories);
        authenticate();
        when(client.getRepository("namespace", "project")).thenReturn(upstream(true));
        assertThrows(InvalidRequestException.class, () -> github.importRepository(request));
        verifyNoInteractions(repositories);
    }

    @Test
    void publicImportAssignsTheApplicationAccountAndPreservesGitHubMetadata() {
        authenticate();
        when(client.getRepository("namespace", "project")).thenReturn(upstream(false));
        when(repositories.saveAndFlush(any())).thenAnswer(call -> {
            Repository repository = call.getArgument(0);
            assertEquals(applicationOwner, repository.getOwnerUserId());
            return repository;
        });
        var created = github.importRepository(new ImportRepositoryRequest("namespace", "project"));
        assertEquals("namespace", created.owner());
        assertEquals("namespace/project", created.fullName());
        assertEquals(42L, created.githubId());
        assertEquals("main", created.defaultBranch());
        assertEquals("Description", created.description());
    }

    @Test
    void repositoryBackedReadsRequireOwnershipBeforeExternalCalls() {
        authenticate();
        assertThrows(ResourceNotFoundException.class, () -> github.getRepository("namespace", "project"));
        assertThrows(ResourceNotFoundException.class, () -> github.getContents("namespace", "project", ""));
        assertThrows(ResourceNotFoundException.class, () -> github.getOwnedRepositoryTree("namespace", "project", "main"));
        verifyNoInteractions(client);
        verify(repositories, times(3)).findByFullNameAndOwnerUserId("namespace/project", applicationOwner);
    }

    @Test
    void ownedReadsRejectChangedIdentityOrPrivateVisibilityBeforeFetchingContent() {
        authenticate();
        var owned = new Repository(applicationOwner);
        owned.setGithubId(42L);
        owned.setOwner("namespace");
        owned.setName("project");
        when(repositories.findByFullNameAndOwnerUserId("namespace/project", applicationOwner)).thenReturn(Optional.of(owned));
        when(client.getRepository("namespace", "project")).thenReturn(upstream(true)).thenReturn(
                new GitHubRepositoryResponse(43L, "project", "namespace/project", "", "", "main",
                        false, new GitHubRepositoryResponse.Owner("namespace"))).thenReturn(upstream(false));
        assertThrows(ResourceNotFoundException.class, () -> github.getContents("namespace", "project", ""));
        assertThrows(ResourceNotFoundException.class, () -> github.getOwnedRepositoryTree("namespace", "project", "main"));
        verify(client, never()).getContents(any(), any(), any());
        verify(client, never()).getPublicRepositoryTree(any(), any(), any());
        when(client.getPublicRepositoryTree("namespace", "project", "main"))
                .thenReturn(new GitHubTreeResponse("tree", new GitHubTreeResponse.TreeEntry[0], false));
        github.getOwnedRepositoryTree("namespace", "project", "main");
        verify(client).getPublicRepositoryTree("namespace", "project", "main");
        verify(client, never()).getRepositoryTree(any(), any(), any());
    }

    @Test
    void revalidatesVisibilityBeforeReturningDirectSourceReads() {
        authenticate();
        var owned = new Repository(applicationOwner);
        owned.setGithubId(42L);
        owned.setOwner("namespace");
        owned.setName("project");
        when(repositories.findByFullNameAndOwnerUserId("namespace/project", applicationOwner)).thenReturn(Optional.of(owned));
        when(client.getRepository("namespace", "project")).thenReturn(upstream(false), upstream(true),
                upstream(false), upstream(true));
        when(client.getPublicRepositoryTree("namespace", "project", "main"))
                .thenReturn(new GitHubTreeResponse("tree", new GitHubTreeResponse.TreeEntry[0], false));
        assertThrows(ResourceNotFoundException.class, () -> github.getContents("namespace", "project", ""));
        assertThrows(ResourceNotFoundException.class, () -> github.getOwnedRepositoryTree("namespace", "project", "main"));
        verify(client, never()).getContents(anyString(), anyString(), anyString());
        verify(client, times(2)).getPublicRepositoryTree("namespace", "project", "main");
        verify(client, never()).getRepositoryTree(any(), any(), any());
    }

    private void authenticate() {
        SecurityContextHolder.getContext().setAuthentication(UsernamePasswordAuthenticationToken.authenticated(
                new BearerAccount(new UserResponse(applicationOwner, "Fixture", "fixture@example.com", Role.USER, Instant.EPOCH)),
                null, List.of()));
    }

    private GitHubRepositoryResponse upstream(boolean isPrivate) {
        return new GitHubRepositoryResponse(42L, "project", "namespace/project", "Description", "https://github.com/namespace/project",
                "main", isPrivate, new GitHubRepositoryResponse.Owner("namespace"));
    }
}
