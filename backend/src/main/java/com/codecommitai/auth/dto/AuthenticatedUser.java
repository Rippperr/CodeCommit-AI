package com.codecommitai.auth.dto;

import com.codecommitai.auth.enums.Role;

import java.util.UUID;

public record AuthenticatedUser(UUID id, String email, Role role) {
}
