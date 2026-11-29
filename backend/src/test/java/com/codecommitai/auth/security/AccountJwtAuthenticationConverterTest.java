package com.codecommitai.auth.security;

import com.codecommitai.auth.entity.User;
import com.codecommitai.auth.enums.Role;
import com.codecommitai.auth.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.InvalidBearerTokenException;

import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class AccountJwtAuthenticationConverterTest {

    @Test
    void mapsThePersistedIdentityWithoutRetainingEntityHashOrToken() {
        var users = mock(UserRepository.class);
        var converter = new AccountJwtAuthenticationConverter(users);
        UUID id = UUID.randomUUID();
        var user = activeUser(id);
        when(users.findById(id)).thenReturn(Optional.of(user));
        var result = converter.convert(token(id, "USER"));

        assertTrue(result.isAuthenticated());
        assertEquals(id.toString(), result.getName());
        assertEquals("ROLE_USER", result.getAuthorities().iterator().next().getAuthority());
        assertEquals(id, assertInstanceOf(BearerAccount.class, result.getPrincipal()).user().id());
        assertNull(result.getCredentials());
        verify(user, never()).getPasswordHash();
        assertFalse(result.toString().contains("synthetic-token"));
    }

    @Test
    void rejectsInconsistentIdentityAndRoles() {
        var users = mock(UserRepository.class);
        var converter = new AccountJwtAuthenticationConverter(users);
        UUID id = UUID.randomUUID();
        var active = activeUser(id);
        var unsupported = activeUser(id);
        var mismatched = activeUser(UUID.randomUUID());
        when(unsupported.getRole()).thenReturn(null);
        when(users.findById(id)).thenReturn(Optional.of(active), Optional.of(unsupported),
                Optional.of(mismatched));

        assertThrows(InvalidBearerTokenException.class, () -> converter.convert(token(id, "ADMIN")));
        assertThrows(InvalidBearerTokenException.class, () -> converter.convert(token(id, "USER")));
        assertThrows(InvalidBearerTokenException.class, () -> converter.convert(token(id, "USER")));
    }

    private static User activeUser(UUID id) {
        var user = mock(User.class);
        when(user.getId()).thenReturn(id);
        when(user.getRole()).thenReturn(Role.USER);
        when(user.isEnabled()).thenReturn(true);
        return user;
    }

    private static Jwt token(UUID id, String role) {
        return Jwt.withTokenValue("synthetic-token").header("alg", "HS256")
                .subject(id.toString()).claim("role", role).build();
    }
}
