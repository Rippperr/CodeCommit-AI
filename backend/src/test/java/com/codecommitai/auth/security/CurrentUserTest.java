package com.codecommitai.auth.security;

import com.codecommitai.auth.dto.UserResponse;
import com.codecommitai.auth.enums.Role;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.authentication.AuthenticationCredentialsNotFoundException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class CurrentUserTest {

    private final CurrentUser currentUser = new CurrentUser();
    private final UUID id = UUID.randomUUID();
    private final BearerAccount account = new BearerAccount(
            new UserResponse(id, "Fixture", "fixture@example.com", Role.USER, Instant.EPOCH));

    @BeforeEach
    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void returnsInternalIdFromAnAuthenticatedBearerPrincipalAndHasNoFallback() {
        SecurityContextHolder.getContext().setAuthentication(
                UsernamePasswordAuthenticationToken.authenticated(account, null, List.of()));
        assertEquals(id, currentUser.requireUserId());
        SecurityContextHolder.clearContext();
        assertRejected();
    }

    @Test
    void rejectsAnonymousAuthenticationEvenWithAnAccountPrincipal() {
        SecurityContextHolder.getContext().setAuthentication(new AnonymousAuthenticationToken(
                "fixture-key", account, List.of(new SimpleGrantedAuthority("ROLE_ANONYMOUS"))));
        assertRejected();
    }

    @Test
    void rejectsAnUnauthenticatedAccountToken() {
        SecurityContextHolder.getContext().setAuthentication(
                UsernamePasswordAuthenticationToken.unauthenticated(account, null));
        assertRejected();
    }

    @Test
    void rejectsAnUnexpectedPrincipalEvenIfItLooksLikeAnAccountId() {
        SecurityContextHolder.getContext().setAuthentication(
                UsernamePasswordAuthenticationToken.authenticated(id.toString(), null, List.of()));
        assertRejected();
    }

    private void assertRejected() {
        var failure = assertThrows(AuthenticationCredentialsNotFoundException.class, currentUser::requireUserId);
        assertEquals("Authentication required", failure.getMessage());
    }
}
