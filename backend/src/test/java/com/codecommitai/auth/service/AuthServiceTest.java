package com.codecommitai.auth.service;

import com.codecommitai.auth.dto.RegisterRequest;
import com.codecommitai.auth.dto.UserResponse;
import com.codecommitai.auth.entity.User;
import com.codecommitai.auth.enums.Role;
import com.codecommitai.auth.repository.UserRepository;
import com.codecommitai.exception.DuplicateResourceException;
import com.codecommitai.exception.InvalidRequestException;
import jakarta.validation.Validation;
import jakarta.validation.ValidatorFactory;
import org.hibernate.exception.ConstraintViolationException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.sql.SQLException;
import java.time.Instant;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class AuthServiceTest {

    private static final String PASSWORD = "  sample passphrase  ";
    private static final String EMAIL = "ada+code@example.com";
    private final ValidatorFactory validators = Validation.buildDefaultValidatorFactory();
    private final UserRepository users = mock(UserRepository.class);
    private final PasswordEncoder encoder = spy(new BCryptPasswordEncoder(4));
    private final AuthService service = new AuthService(encoder, users, validators.getValidator());

    @AfterEach
    void closeValidatorFactory() {
        validators.close();
    }

    @Test
    void registersNormalizedUserAndMapsPersistedFields() {
        UUID id = UUID.randomUUID();
        Instant created = Instant.parse("2026-01-01T00:00:00Z");
        User saved = mock(User.class);
        when(saved.getId()).thenReturn(id);
        when(saved.getDisplayName()).thenReturn("Ada");
        when(saved.getEmail()).thenReturn(EMAIL);
        when(saved.getRole()).thenReturn(Role.USER);
        when(saved.getCreatedAt()).thenReturn(created);
        when(users.saveAndFlush(any(User.class))).thenReturn(saved);

        var response = service.register(request());

        assertEquals(new UserResponse(id, "Ada", EMAIL, Role.USER, created), response);
        var candidate = ArgumentCaptor.forClass(User.class);
        var order = inOrder(users, encoder);
        order.verify(users).existsByEmail(EMAIL);
        order.verify(encoder).encode(PASSWORD);
        order.verify(users).saveAndFlush(candidate.capture());
        User user = candidate.getValue();
        assertEquals(EMAIL, user.getEmail());
        assertEquals("Ada", user.getDisplayName());
        assertEquals(Role.USER, user.getRole());
        assertTrue(user.isEnabled());
        assertTrue(encoder.matches(PASSWORD, user.getPasswordHash()));
        assertFalse(encoder.matches(PASSWORD.strip(), user.getPasswordHash()));
        assertFalse(response.toString().contains(user.getPasswordHash()));
    }

    @Test
    void rejectsInvalidDirectInputWithoutTouchingRepositoryOrEncoder() {
        assertThrows(InvalidRequestException.class, () -> service.register(null));
        assertThrows(InvalidRequestException.class,
                () -> service.register(new RegisterRequest("Ada", "not an email", PASSWORD)));
        var failure = assertThrows(InvalidRequestException.class,
                () -> service.register(new RegisterRequest("Ada", EMAIL, "short-secret")));
        assertEquals("Invalid registration details", failure.getMessage());
        verifyNoInteractions(users, encoder);
    }

    @Test
    void knownDuplicateSkipsHashingAndInsertion() {
        when(users.existsByEmail(EMAIL)).thenReturn(true);
        var failure = assertThrows(DuplicateResourceException.class, () -> service.register(request()));
        assertFalse(failure.getMessage().contains(EMAIL));
        verifyNoInteractions(encoder);
        verify(users, never()).saveAndFlush(any());
    }

    @Test
    void translatesEmailConstraintViolationAfterDuplicatePrecheckMisses() {
        when(users.saveAndFlush(any(User.class))).thenThrow(violation("uq_users_email", "23505"));
        var failure = assertThrows(DuplicateResourceException.class, () -> service.register(request()));
        assertEquals("An account with this email already exists", failure.getMessage());
        assertNull(failure.getCause());
        verify(users).existsByEmail(EMAIL);
    }

    @Test
    void propagatesOtherIntegrityFailuresUnchanged() {
        for (var failure : java.util.List.of(violation("uq_other", "23505"),
                violation("chk_users_role", "23514"), violation(null, "23505"))) {
            doThrow(failure).when(users).saveAndFlush(any(User.class));
            assertSame(failure, assertThrows(DataIntegrityViolationException.class, () -> service.register(request())));
        }
    }

    private RegisterRequest request() {
        return new RegisterRequest(" Ada ", " ADA+CODE@EXAMPLE.COM ", PASSWORD);
    }

    private DataIntegrityViolationException violation(String constraint, String sqlState) {
        return new DataIntegrityViolationException("synthetic persistence failure",
                new ConstraintViolationException("synthetic violation", new SQLException("synthetic detail", sqlState),
                        constraint));
    }
}
