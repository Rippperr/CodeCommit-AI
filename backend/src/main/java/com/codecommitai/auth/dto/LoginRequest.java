package com.codecommitai.auth.dto;

import com.codecommitai.auth.validation.EmailNormalizer;
import com.codecommitai.auth.validation.PasswordPolicy;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record LoginRequest(
        @NotBlank(message = "Email is required")
        @Size(max = EmailNormalizer.MAX_LENGTH, message = "Email must not exceed 254 characters")
        @Pattern(regexp = EmailNormalizer.FORMAT, message = "Enter a valid email address")
        String email,

        @JsonProperty(access = JsonProperty.Access.WRITE_ONLY)
        String password
) {
    public LoginRequest {
        email = EmailNormalizer.canonicalize(email);
    }

    @JsonIgnore
    @AssertTrue(message = "Password is required and must fit within 72 UTF-8 bytes without NUL or malformed Unicode")
    public boolean isPasswordValid() {
        return PasswordPolicy.isValidCredentialInput(password);
    }

    @Override
    public String toString() {
        return "LoginRequest[email=<redacted>, password=<redacted>]";
    }
}
