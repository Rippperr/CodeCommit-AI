package com.codecommitai.auth.dto;

import com.codecommitai.auth.entity.User;
import com.codecommitai.auth.enums.Role;

import java.time.Instant;
import java.util.UUID;

public record UserResponse(UUID id, String displayName, String email, Role role, Instant createdAt) {

    public static UserResponse from(User user) {
        return new UserResponse(user.getId(), user.getDisplayName(), user.getEmail(), user.getRole(), user.getCreatedAt());
    }
}
