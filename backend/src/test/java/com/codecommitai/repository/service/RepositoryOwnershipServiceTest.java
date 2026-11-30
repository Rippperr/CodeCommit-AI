package com.codecommitai.repository.service;

import com.codecommitai.auth.dto.UserResponse;
import com.codecommitai.auth.enums.Role;
import com.codecommitai.auth.security.BearerAccount;
import com.codecommitai.auth.security.CurrentUser;
import com.codecommitai.codechunk.repository.CodeChunkRepository;
import com.codecommitai.exception.ResourceNotFoundException;
import com.codecommitai.indexing.entity.IndexingJob;
import com.codecommitai.indexing.repository.IndexingJobRepository;
import com.codecommitai.repository.entity.Repository;
import com.codecommitai.repository.repository.RepositoryRepository;
import com.codecommitai.repositoryfile.entity.RepositoryFile;
import com.codecommitai.repositoryfile.repository.RepositoryFileRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.security.authentication.AuthenticationCredentialsNotFoundException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class RepositoryOwnershipServiceTest {

    private final RepositoryRepository repositories = mock(RepositoryRepository.class);
    private final RepositoryFileRepository files = mock(RepositoryFileRepository.class);
    private final CodeChunkRepository chunks = mock(CodeChunkRepository.class);
    private final IndexingJobRepository jobs = mock(IndexingJobRepository.class);
    private final RepositoryOwnershipService ownership =
            new RepositoryOwnershipService(new CurrentUser(), repositories, files, chunks, jobs);
    private final UUID owner = UUID.randomUUID();

    @AfterEach
    void clearIdentity() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void requiresScopedQueriesForOwnedResources() {
        authenticate();
        UUID id = UUID.randomUUID();
        var owned = new Repository(owner);
        when(repositories.findByIdAndOwnerUserId(id, owner)).thenReturn(Optional.of(owned));
        when(repositories.findByFullNameAndOwnerUserId("test/public", owner)).thenReturn(Optional.of(owned));
        when(repositories.findAllByOwnerUserId(owner)).thenReturn(List.of(owned));
        assertSame(owned, ownership.requireOwnedRepository(id));
        assertSame(owned, ownership.requireOwnedRepositoryByFullName("test/public"));
        assertEquals(List.of(owned), ownership.findOwnedRepositories());
        verify(repositories).findByIdAndOwnerUserId(id, owner);
        verify(repositories).findByFullNameAndOwnerUserId("test/public", owner);
        verify(repositories).findAllByOwnerUserId(owner);
        verifyNoMoreInteractions(repositories);
    }

    @Test
    void missesAreConcealedAndPersistenceFailuresPropagate() {
        authenticate();
        UUID id = UUID.randomUUID();
        assertEquals("Repository not found",
                assertThrows(ResourceNotFoundException.class, () -> ownership.requireOwnedRepository(id)).getMessage());
        assertEquals("Repository not found", assertThrows(ResourceNotFoundException.class,
                () -> ownership.requireOwnedRepositoryByFullName("test/foreign")).getMessage());
        var failure = new DataAccessResourceFailureException("fixture failure");
        when(repositories.findByIdAndOwnerUserId(id, owner)).thenThrow(failure);
        assertSame(failure, assertThrows(DataAccessResourceFailureException.class,
                () -> ownership.requireOwnedRepository(id)));
        verify(repositories, never()).findById(any());
    }

    @Test
    void rejectsMissingAndUnexpectedAuthenticationBeforeAnyQuery() {
        SecurityContextHolder.clearContext();
        assertThrows(AuthenticationCredentialsNotFoundException.class, ownership::findOwnedRepositories);
        SecurityContextHolder.getContext().setAuthentication(
                UsernamePasswordAuthenticationToken.authenticated(owner.toString(), null, List.of()));
        assertThrows(AuthenticationCredentialsNotFoundException.class, ownership::findOwnedRepositories);
        verifyNoInteractions(repositories);
    }

    @Test
    void resolvesEveryChildByOwnerAndRejectsIdsFromOtherResourceTypes() {
        authenticate();
        var fileId = UUID.randomUUID();
        var chunkId = UUID.randomUUID();
        var jobId = UUID.randomUUID();
        var repoId = UUID.randomUUID();
        var file = new RepositoryFile();
        var job = new IndexingJob();
        when(files.findOwnedFile(fileId, owner)).thenReturn(Optional.of(file));
        when(chunks.findOwnedChunkRepositoryId(chunkId, owner)).thenReturn(Optional.of(repoId));
        when(jobs.findOwnedJob(jobId, owner)).thenReturn(Optional.of(job));
        assertSame(file, ownership.requireOwnedFile(fileId));
        assertEquals(repoId, ownership.requireOwnedChunkRepositoryId(chunkId));
        assertSame(job, ownership.requireOwnedJob(jobId));
        assertThrows(ResourceNotFoundException.class, () -> ownership.requireOwnedFile(jobId));
        assertThrows(ResourceNotFoundException.class, () -> ownership.requireOwnedChunkRepositoryId(fileId));
        assertThrows(ResourceNotFoundException.class, () -> ownership.requireOwnedJob(chunkId));
        var failure = new DataAccessResourceFailureException("fixture failure");
        when(jobs.findOwnedJob(jobId, owner)).thenThrow(failure);
        assertSame(failure, assertThrows(DataAccessResourceFailureException.class, () -> ownership.requireOwnedJob(jobId)));
        verifyNoInteractions(repositories);
    }

    @Test
    void rejectsUnauthenticatedChildRequestsBeforeQuerying() {
        SecurityContextHolder.clearContext();
        UUID id = UUID.randomUUID();
        assertThrows(AuthenticationCredentialsNotFoundException.class, () -> ownership.requireOwnedFile(id));
        assertThrows(AuthenticationCredentialsNotFoundException.class, () -> ownership.requireOwnedChunkRepositoryId(id));
        assertThrows(AuthenticationCredentialsNotFoundException.class, () -> ownership.requireOwnedJob(id));
        verifyNoInteractions(files, chunks, jobs);
    }

    private void authenticate() {
        SecurityContextHolder.getContext().setAuthentication(UsernamePasswordAuthenticationToken.authenticated(
                new BearerAccount(new UserResponse(owner, "Fixture", "fixture@example.com", Role.USER, Instant.EPOCH)),
                null, List.of()));
    }
}
