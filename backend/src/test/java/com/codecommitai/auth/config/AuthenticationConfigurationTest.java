package com.codecommitai.auth.config;

import com.codecommitai.auth.entity.User;
import com.codecommitai.auth.enums.Role;
import com.codecommitai.auth.repository.UserRepository;
import com.codecommitai.auth.security.CustomUserDetailsService;
import com.codecommitai.auth.security.UserPrincipal;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class AuthenticationConfigurationTest {

    @Test
    void usesInjectedEncoderAndErasesSuccessfulCredentials() {
        var users = mock(UserRepository.class);
        var encoder = spy(new BCryptPasswordEncoder(4));
        String hash = encoder.encode("exact password");
        var user = new User("ada@example.com", "Ada", hash);
        when(users.findByEmail("ada@example.com")).thenReturn(Optional.of(user));
        var config = new AuthenticationConfiguration();
        var provider = config.daoAuthenticationProvider(new CustomUserDetailsService(users), encoder);
        var manager = config.authenticationManager(provider);

        assertEquals(List.of(provider), manager.getProviders());
        assertTrue(manager.isEraseCredentialsAfterAuthentication());
        var result = manager.authenticate(UsernamePasswordAuthenticationToken.unauthenticated("ada@example.com", "exact password"));
        assertTrue(result.isAuthenticated());
        assertEquals(Role.USER, assertInstanceOf(UserPrincipal.class, result.getPrincipal()).getRole());
        assertNull(result.getCredentials());
        assertNull(((UserPrincipal) result.getPrincipal()).getPassword());
        verify(encoder).matches("exact password", hash);
    }

    @Test
    void concealsUnknownUserAndStillPerformsPasswordComparison() {
        var users = mock(UserRepository.class);
        var encoder = spy(new BCryptPasswordEncoder(4));
        var config = new AuthenticationConfiguration();
        var manager = config.authenticationManager(config.daoAuthenticationProvider(new CustomUserDetailsService(users), encoder));

        assertThrows(BadCredentialsException.class, () -> manager.authenticate(
                UsernamePasswordAuthenticationToken.unauthenticated("missing@example.com", "exact password")));
        verify(encoder).matches(eq("exact password"), startsWith("$2"));
    }
}
