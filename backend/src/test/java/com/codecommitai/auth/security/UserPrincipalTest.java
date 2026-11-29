package com.codecommitai.auth.security;

import com.codecommitai.auth.entity.User;
import com.codecommitai.auth.enums.Role;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class UserPrincipalTest {

    @Test
    void copiesAccountStateAndErasesOnlyItsOwnHash() {
        var user = mock(User.class);
        var id = UUID.randomUUID();
        when(user.getId()).thenReturn(id);
        when(user.getEmail()).thenReturn("ada@example.com");
        when(user.getRole()).thenReturn(Role.USER);
        when(user.getPasswordHash()).thenReturn("synthetic-hash");
        when(user.isEnabled()).thenReturn(true, false);
        var principal = new UserPrincipal(user);
        var disabled = new UserPrincipal(user);

        assertEquals(id, principal.getId());
        assertEquals("ada@example.com", principal.getUsername());
        assertEquals(Role.USER, principal.getRole());
        assertEquals("ROLE_USER", principal.getAuthorities().getFirst().getAuthority());
        assertThrows(UnsupportedOperationException.class, () -> principal.getAuthorities().clear());
        assertTrue(principal.isEnabled());
        assertFalse(disabled.isEnabled());
        assertTrue(principal.isAccountNonExpired());
        assertTrue(principal.isAccountNonLocked());
        assertTrue(principal.isCredentialsNonExpired());
        assertEquals("synthetic-hash", principal.getPassword());
        assertFalse(principal.toString().contains("synthetic-hash"));
        var json = JsonMapper.builder().build().valueToTree(principal);
        assertFalse(json.has("password"));
        assertFalse(json.toString().contains("synthetic-hash"));
        principal.eraseCredentials();
        assertNull(principal.getPassword());
        assertEquals("synthetic-hash", user.getPasswordHash());
        assertEquals("synthetic-hash", disabled.getPassword());
    }
}
