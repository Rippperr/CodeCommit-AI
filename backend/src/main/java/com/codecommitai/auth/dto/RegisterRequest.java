package com.codecommitai.auth.dto;

import com.codecommitai.auth.validation.EmailNormalizer;
import com.codecommitai.auth.validation.PasswordPolicy;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record RegisterRequest(
        @NotBlank(message = "Display name is required")
        @Size(max = 100, message = "Display name must not exceed 100 characters")
        String displayName,

        @NotBlank(message = "Email is required")
        @Size(max = EmailNormalizer.MAX_LENGTH, message = "Email must not exceed 254 characters")
        @Pattern(regexp = EmailNormalizer.FORMAT, message = "Enter a valid email address")
        String email,

        @JsonProperty(access = JsonProperty.Access.WRITE_ONLY)
        String password
) {
    public RegisterRequest {
        // JSON binding constructs the record before Bean Validation validates its normalized fields.
        displayName = displayName == null ? null : displayName.strip();
        email = EmailNormalizer.canonicalize(email);
    }

    @JsonIgnore
    @AssertTrue(message = PasswordPolicy.VALIDATION_MESSAGE)
    public boolean isPasswordValid() {
        return PasswordPolicy.isValid(password);
    }

    @Override
    public String toString() {
        return "RegisterRequest[password=<redacted>]";
    }
}
