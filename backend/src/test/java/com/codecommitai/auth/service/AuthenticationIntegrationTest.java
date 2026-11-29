package com.codecommitai.auth.service;

import com.codecommitai.auth.dto.LoginRequest;
import com.codecommitai.auth.dto.RegisterRequest;
import com.codecommitai.auth.enums.Role;
import com.codecommitai.auth.repository.UserRepository;
import com.codecommitai.auth.security.UserPrincipal;
import com.codecommitai.exception.InvalidCredentialsException;
import com.codecommitai.exception.InvalidRequestException;
import com.codecommitai.support.PostgresIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.authentication.ProviderManager;
import org.springframework.security.core.Authentication;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class AuthenticationIntegrationTest extends PostgresIntegrationTest {

    private static final String PASSWORD = "  original fixture passphrase  ";

    @Autowired private AuthService registration;
    @Autowired private AuthenticationService authentication;
    @Autowired private UserRepository users;
    @Autowired private TransactionTemplate transactions;
    @MockitoSpyBean private ProviderManager manager;

    @Test
    void authenticatesNormalizedEmailAndErasesCredentialsWithoutChangingStoredHash() {
        String email = newEmail();
        var account = registration.register(new RegisterRequest("Ada", email, PASSWORD));
        String storedHash = users.findByEmail(email).orElseThrow().getPasswordHash();
        var requestToken = new AtomicReference<Authentication>();
        var resultToken = new AtomicReference<Authentication>();
        doAnswer(call -> {
            requestToken.set(call.getArgument(0, Authentication.class));
            var result = (Authentication) call.callRealMethod();
            resultToken.set(result);
            return result;
        }).when(manager).authenticate(argThat(attempt -> email.equals(attempt.getName())));

        var identity = authentication.authenticate(new LoginRequest(" " + email.toUpperCase(Locale.ROOT) + " ", PASSWORD));
        assertEquals(account.id(), identity.id());
        assertEquals(email, identity.email());
        assertEquals(Role.USER, identity.role());
        assertNull(requestToken.get().getCredentials());
        var result = resultToken.get();
        assertTrue(result.isAuthenticated());
        assertNull(result.getCredentials());
        assertEquals("ROLE_USER", result.getAuthorities().iterator().next().getAuthority());
        assertNull(assertInstanceOf(UserPrincipal.class, result.getPrincipal()).getPassword());
        assertEquals(identity, authentication.authenticate(new LoginRequest(email, PASSWORD)));
        assertEquals(storedHash, users.findByEmail(email).orElseThrow().getPasswordHash());
    }

    @Test
    void wrongUnknownAndDisabledAccountsHaveIdenticalCredentialFailures() {
        String email = newEmail();
        String disabledEmail = newEmail();
        registration.register(new RegisterRequest("Ada", email, PASSWORD));
        var disabled = registration.register(new RegisterRequest("Disabled", disabledEmail, PASSWORD));
        assertEquals(1, db.update("update users set enabled = false where id = ?", disabled.id()));

        for (var attempt : List.of(new LoginRequest(email, PASSWORD.strip()),
                new LoginRequest(newEmail(), PASSWORD), new LoginRequest(disabledEmail, PASSWORD))) {
            var failure = assertThrows(InvalidCredentialsException.class, () -> authentication.authenticate(attempt));
            assertEquals("Invalid credentials", failure.getMessage());
            assertNull(failure.getCause());
        }
    }

    @Test
    void invalidInputAndAmbientTransactionAreRejectedBeforeCredentialVerification() {
        String email = newEmail();
        assertThrows(InvalidRequestException.class, () -> authentication.authenticate(new LoginRequest(email, "")));
        assertThrows(IllegalTransactionStateException.class, () -> transactions.executeWithoutResult(status ->
                authentication.authenticate(new LoginRequest(email, PASSWORD))));
        verify(manager, never()).authenticate(any());
        assertFalse(users.existsByEmail(email));
    }

    private String newEmail() {
        return UUID.randomUUID() + "@example.com";
    }
}
