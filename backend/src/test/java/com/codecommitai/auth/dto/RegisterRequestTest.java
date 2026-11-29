package com.codecommitai.auth.dto;

import jakarta.validation.Validation;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

class RegisterRequestTest {

    @Test
    void normalizesBeforeValidationAndPreservesPasswordInMemory() {
        String password = "  pass phrase here  ";
        JsonMapper mapper = JsonMapper.builder().build();
        RegisterRequest request = mapper.readValue("""
                {"displayName":"  Ada  ","email":"  ADA+CODE@EXAMPLE.COM  ","password":"  pass phrase here  "}
                """, RegisterRequest.class);
        try (var factory = Validation.buildDefaultValidatorFactory()) {
            assertTrue(factory.getValidator().validate(request).isEmpty());
            assertEquals("Ada", request.displayName());
            assertEquals("ada+code@example.com", request.email());
            assertEquals(password, request.password());
            assertFalse(request.toString().contains(password));
            assertFalse(mapper.writeValueAsString(request).contains("password"));
        }
    }

    @Test
    void reportsSafeFieldViolationsForInvalidInput() {
        String rejected = "short-secret";
        try (var factory = Validation.buildDefaultValidatorFactory()) {
            var validator = factory.getValidator();
            assertTrue(validator.validate(new RegisterRequest(" " + "x".repeat(100) + " ",
                    "a@example.com", "a".repeat(15))).isEmpty());
            var violations = validator.validate(new RegisterRequest("x".repeat(101), "bad address", rejected));
            assertEquals(Set.of("displayName", "email", "passwordValid"), violations.stream()
                    .map(violation -> violation.getPropertyPath().toString()).collect(Collectors.toSet()));
            assertTrue(violations.stream().noneMatch(violation -> violation.getMessage().contains(rejected)));
        }
    }
}
