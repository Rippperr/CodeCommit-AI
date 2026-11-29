package com.codecommitai.auth.service;

import com.codecommitai.auth.dto.AuthenticatedUser;
import com.codecommitai.auth.dto.LoginRequest;
import com.codecommitai.auth.security.UserPrincipal;
import com.codecommitai.exception.InvalidCredentialsException;
import com.codecommitai.exception.InvalidRequestException;
import jakarta.validation.Validator;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.DisabledException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.CredentialsContainer;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuthenticationService {

    private final AuthenticationManager manager;
    private final Validator validator;

    public AuthenticationService(AuthenticationManager manager, Validator validator) {
        this.manager = manager;
        this.validator = validator;
    }

    @Transactional(propagation = Propagation.NEVER)
    public AuthenticatedUser authenticate(LoginRequest request) {
        if (request == null || !validator.validate(request).isEmpty()) {
            throw new InvalidRequestException("Invalid login details");
        }

        var attempt = UsernamePasswordAuthenticationToken.unauthenticated(request.email(), request.password());
        Authentication result = null;
        try {
            result = manager.authenticate(attempt);
            if (result == null || !result.isAuthenticated() || !(result.getPrincipal() instanceof UserPrincipal principal)) {
                throw new IllegalStateException("Unexpected authentication result");
            }
            return new AuthenticatedUser(principal.getId(), principal.getUsername(), principal.getRole());
        } catch (BadCredentialsException | UsernameNotFoundException | DisabledException rejected) {
            throw new InvalidCredentialsException();
        } finally {
            attempt.eraseCredentials();
            if (result instanceof CredentialsContainer credentials) {
                credentials.eraseCredentials();
            }
        }
    }
}
