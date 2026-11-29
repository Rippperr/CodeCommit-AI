package com.codecommitai.auth.security;

import com.codecommitai.auth.repository.UserRepository;
import com.codecommitai.auth.validation.EmailNormalizer;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

@Service
public class CustomUserDetailsService implements UserDetailsService {

    private static final String NOT_FOUND = "User not found";
    private final UserRepository users;

    public CustomUserDetailsService(UserRepository users) {
        this.users = users;
    }

    @Override
    public UserPrincipal loadUserByUsername(String username) {
        String email;
        try {
            email = EmailNormalizer.normalize(username);
        } catch (IllegalArgumentException invalidIdentifier) {
            throw new UsernameNotFoundException(NOT_FOUND);
        }
        return users.findByEmail(email)
                .map(UserPrincipal::new)
                .orElseThrow(() -> new UsernameNotFoundException(NOT_FOUND));
    }
}
