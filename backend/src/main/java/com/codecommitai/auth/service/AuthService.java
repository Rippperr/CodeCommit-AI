package com.codecommitai.auth.service;

import com.codecommitai.auth.dto.RegisterRequest;
import com.codecommitai.auth.dto.UserResponse;
import com.codecommitai.auth.entity.User;
import com.codecommitai.auth.repository.UserRepository;
import com.codecommitai.exception.DuplicateResourceException;
import com.codecommitai.exception.InvalidRequestException;
import jakarta.validation.Validator;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuthService {

    private static final String EMAIL_UNIQUE_CONSTRAINT = "uq_users_email";
    private static final String UNIQUE_VIOLATION_SQL_STATE = "23505";
    private static final String DUPLICATE_EMAIL_MESSAGE = "An account with this email already exists";

    private final PasswordEncoder passwordEncoder;
    private final UserRepository users;
    private final Validator validator;

    public AuthService(PasswordEncoder passwordEncoder, UserRepository users, Validator validator) {
        this.passwordEncoder = passwordEncoder;
        this.users = users;
        this.validator = validator;
    }

    // BCrypt runs without an ambient transaction. The repository owns the insert transaction.
    @Transactional(propagation = Propagation.NEVER)
    public UserResponse register(RegisterRequest request) {
        if (request == null || !validator.validate(request).isEmpty()) {
            throw new InvalidRequestException("Invalid registration details");
        }

        // RegisterRequest canonicalizes email before validation.
        String email = request.email();
        if (users.existsByEmail(email)) {
            throw new DuplicateResourceException(DUPLICATE_EMAIL_MESSAGE);
        }

        String passwordHash = passwordEncoder.encode(request.password());
        User user = new User(email, request.displayName(), passwordHash);
        try {
            return UserResponse.from(users.saveAndFlush(user));
        } catch (DataIntegrityViolationException failure) {
            if (isDuplicateEmail(failure)) {
                throw new DuplicateResourceException(DUPLICATE_EMAIL_MESSAGE);
            }
            throw failure;
        }
    }

    private boolean isDuplicateEmail(Throwable failure) {
        for (Throwable cause = failure.getCause(); cause != null; cause = cause.getCause()) {
            if (cause instanceof ConstraintViolationException violation
                    && EMAIL_UNIQUE_CONSTRAINT.equals(violation.getConstraintName())
                    && UNIQUE_VIOLATION_SQL_STATE.equals(violation.getSQLState())) {
                return true;
            }
        }
        return false;
    }
}
