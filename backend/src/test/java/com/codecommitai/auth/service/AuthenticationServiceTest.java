package com.codecommitai.auth.service;

import com.codecommitai.auth.config.AuthenticationConfiguration;
import com.codecommitai.auth.dto.AuthenticatedUser;
import com.codecommitai.auth.dto.LoginRequest;
import com.codecommitai.auth.entity.User;
import com.codecommitai.auth.enums.Role;
import com.codecommitai.auth.repository.UserRepository;
import com.codecommitai.auth.security.CustomUserDetailsService;
import com.codecommitai.auth.security.UserPrincipal;
import com.codecommitai.exception.InvalidCredentialsException;
import com.codecommitai.exception.InvalidRequestException;
import jakarta.validation.Validation;
import jakarta.validation.ValidatorFactory;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.InternalAuthenticationServiceException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import tools.jackson.databind.json.JsonMapper;

import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class AuthenticationServiceTest {

    private static final String EMAIL = "ada@example.com";
    private static final String PASSWORD = "  sample password  ";
    private static final ValidatorFactory VALIDATORS = Validation.buildDefaultValidatorFactory();

    @AfterAll
    static void closeValidators() {
        VALIDATORS.close();
    }

    @Test
    void passesExactCredentialsToManagerAndErasesBothTokens() {
        var id = UUID.randomUUID();
        var user = mock(User.class);
        when(user.getId()).thenReturn(id);
        when(user.getEmail()).thenReturn(EMAIL);
        when(user.getRole()).thenReturn(Role.USER);
        when(user.getPasswordHash()).thenReturn("synthetic-hash");
        var principal = new UserPrincipal(user);
        var result = UsernamePasswordAuthenticationToken.authenticated(principal, PASSWORD, principal.getAuthorities());
        var manager = mock(AuthenticationManager.class);
        when(manager.authenticate(any())).thenAnswer(call -> {
            var attempt = call.getArgument(0, UsernamePasswordAuthenticationToken.class);
            assertFalse(attempt.isAuthenticated());
            assertEquals(EMAIL, attempt.getName());
            assertEquals(PASSWORD, attempt.getCredentials());
            return result;
        });

        var identity = service(manager).authenticate(new LoginRequest(" ADA@EXAMPLE.COM ", PASSWORD));
        assertEquals(new AuthenticatedUser(id, EMAIL, Role.USER), identity);
        var json = JsonMapper.builder().build().valueToTree(identity);
        assertEquals(3, json.size());
        assertFalse(json.toString().contains("synthetic-hash"));
        verify(manager).authenticate(argThat(attempt -> attempt.getCredentials() == null));
        assertNull(result.getCredentials());
        assertNull(principal.getPassword());
    }

    @Test
    void invalidRequestsDoNotReachManager() {
        var manager = mock(AuthenticationManager.class);
        var service = service(manager);
        assertThrows(InvalidRequestException.class, () -> service.authenticate(null));
        assertThrows(InvalidRequestException.class, () -> service.authenticate(new LoginRequest("invalid", PASSWORD)));
        assertThrows(InvalidRequestException.class, () -> service.authenticate(new LoginRequest(EMAIL, "")));
        verifyNoInteractions(manager);
    }

    @Test
    void realProviderConcealsCredentialFailuresAndPreservesInfrastructureFailures() {
        var users = mock(UserRepository.class);
        var encoder = new BCryptPasswordEncoder(4);
        var enabled = new User(EMAIL, "Ada", encoder.encode(PASSWORD));
        var disabled = mock(User.class);
        when(disabled.getRole()).thenReturn(Role.USER);
        when(disabled.getEmail()).thenReturn("disabled@example.com");
        when(disabled.getPasswordHash()).thenReturn(enabled.getPasswordHash());
        when(users.findByEmail(EMAIL)).thenReturn(Optional.of(enabled));
        when(users.findByEmail("disabled@example.com")).thenReturn(Optional.of(disabled));
        var infrastructureFailure = new DataAccessResourceFailureException("fixture failure");
        when(users.findByEmail("fault@example.com")).thenThrow(infrastructureFailure);
        var config = new AuthenticationConfiguration();
        var manager = spy(config.authenticationManager(
                config.daoAuthenticationProvider(new CustomUserDetailsService(users), encoder)));
        var service = service(manager);

        for (var request : java.util.List.of(new LoginRequest(EMAIL, "wrong"),
                new LoginRequest("missing@example.com", PASSWORD), new LoginRequest("disabled@example.com", PASSWORD))) {
            var failure = assertThrows(InvalidCredentialsException.class, () -> service.authenticate(request));
            assertEquals("Invalid credentials", failure.getMessage());
            assertNull(failure.getCause());
        }
        assertSame(infrastructureFailure, assertThrows(InternalAuthenticationServiceException.class,
                () -> service.authenticate(new LoginRequest("fault@example.com", PASSWORD))).getCause());
        verify(manager, times(4)).authenticate(argThat(attempt -> attempt.getCredentials() == null));
    }

    @Test
    void rejectsNullUnauthenticatedAndUnexpectedManagerResults() {
        var manager = mock(AuthenticationManager.class);
        var unauthenticated = UsernamePasswordAuthenticationToken.unauthenticated(EMAIL, PASSWORD);
        var unexpected = UsernamePasswordAuthenticationToken.authenticated(EMAIL, PASSWORD, java.util.List.of());
        when(manager.authenticate(any())).thenReturn(null, unauthenticated, unexpected);
        var service = service(manager);
        for (int i = 0; i < 3; i++) {
            assertThrows(IllegalStateException.class, () -> service.authenticate(new LoginRequest(EMAIL, PASSWORD)));
        }
        assertNull(unauthenticated.getCredentials());
        assertNull(unexpected.getCredentials());
        verify(manager, times(3)).authenticate(argThat(attempt -> attempt.getCredentials() == null));
    }

    private AuthenticationService service(AuthenticationManager manager) {
        return new AuthenticationService(manager, VALIDATORS.getValidator());
    }
}
