package com.codecommitai.repository.service;

import com.codecommitai.auth.dto.UserResponse;
import com.codecommitai.auth.enums.Role;
import com.codecommitai.auth.security.BearerAccount;
import com.codecommitai.auth.security.CurrentUser;
import com.codecommitai.exception.ResourceNotFoundException;
import com.codecommitai.repository.entity.Repository;
import com.codecommitai.repository.repository.RepositoryRepository;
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
    private final RepositoryOwnershipService ownership = new RepositoryOwnershipService(new CurrentUser(), repositories);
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

    private void authenticate() {
        SecurityContextHolder.getContext().setAuthentication(UsernamePasswordAuthenticationToken.authenticated(
                new BearerAccount(new UserResponse(owner, "Fixture", "fixture@example.com", Role.USER, Instant.EPOCH)),
                null, List.of()));
    }
}
