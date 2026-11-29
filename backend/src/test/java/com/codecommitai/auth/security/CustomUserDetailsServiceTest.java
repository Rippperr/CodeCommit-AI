package com.codecommitai.auth.security;

import com.codecommitai.auth.entity.User;
import com.codecommitai.auth.enums.Role;
import com.codecommitai.auth.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.security.core.userdetails.UsernameNotFoundException;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class CustomUserDetailsServiceTest {

    private final UserRepository users = mock(UserRepository.class);
    private final CustomUserDetailsService service = new CustomUserDetailsService(users);

    @Test
    void normalizesLookupAndReturnsIndependentPrincipals() {
        var user = mock(User.class);
        when(user.getEmail()).thenReturn("ada@example.com");
        when(user.getRole()).thenReturn(Role.USER);
        when(user.getPasswordHash()).thenReturn("synthetic-hash");
        when(user.isEnabled()).thenReturn(true, false);
        when(users.findByEmail("ada@example.com")).thenReturn(Optional.of(user));

        var first = service.loadUserByUsername(" ADA@EXAMPLE.COM ");
        var second = service.loadUserByUsername("ada@example.com");
        verify(users, times(2)).findByEmail("ada@example.com");
        assertNotSame(first, second);
        assertTrue(first.isEnabled());
        assertFalse(second.isEnabled());
        first.eraseCredentials();
        assertEquals("synthetic-hash", second.getPassword());
    }

    @Test
    void missingAndInvalidIdentifiersHaveSameGenericFailure() {
        var invalid = assertThrows(UsernameNotFoundException.class, () -> service.loadUserByUsername("invalid"));
        verifyNoInteractions(users);
        var missing = assertThrows(UsernameNotFoundException.class, () -> service.loadUserByUsername("ada@example.com"));
        assertEquals("User not found", invalid.getMessage());
        assertEquals(invalid.getMessage(), missing.getMessage());
    }

    @Test
    void persistenceErrorsPropagate() {
        var failure = new DataAccessResourceFailureException("fixture failure");
        when(users.findByEmail("ada@example.com")).thenThrow(failure);
        assertSame(failure, assertThrows(DataAccessResourceFailureException.class,
                () -> service.loadUserByUsername("ada@example.com")));
    }
}
