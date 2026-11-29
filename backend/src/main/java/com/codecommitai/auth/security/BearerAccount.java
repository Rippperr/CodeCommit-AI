package com.codecommitai.auth.security;

import com.codecommitai.auth.dto.UserResponse;

import java.security.Principal;

public record BearerAccount(UserResponse user) implements Principal {

    @Override
    public String getName() {
        return user.id().toString();
    }
}
