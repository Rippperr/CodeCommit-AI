package com.codecommitai.auth.dto;

import jakarta.validation.Validation;
import jakarta.validation.ValidatorFactory;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

class LoginRequestTest {

    private static final String EMAIL = "ada+tag@example.com";
    private static final ValidatorFactory VALIDATORS = Validation.buildDefaultValidatorFactory();

    @AfterAll
    static void closeValidatorFactory() {
        VALIDATORS.close();
    }

    @Test
    void canonicalizesEmailAndPreservesPasswordThroughJsonBinding() {
        var mapper = JsonMapper.builder().build();
        var request = mapper.readValue("""
                {"email":"  ADA+TAG@EXAMPLE.COM  ","password":"  exact  "}
                """, LoginRequest.class);
        assertEquals(EMAIL, request.email());
        assertEquals("  exact  ", request.password());
        assertTrue(invalidFields(request).isEmpty());
        var json = mapper.readTree(mapper.writeValueAsString(request));
        assertEquals(1, json.size());
        assertEquals(EMAIL, json.get("email").asString());
        assertEquals("LoginRequest[email=<redacted>, password=<redacted>]", request.toString());
    }

    @Test
    void rejectsMissingEmptyAndInvalidCredentials() {
        var mapper = JsonMapper.builder().build();
        assertEquals(Set.of("email", "passwordValid"), invalidFields(mapper.readValue("{}", LoginRequest.class)));
        assertEquals(Set.of("email", "passwordValid"), invalidFields(new LoginRequest("", "")));
        assertEquals(Set.of("email"), invalidFields(new LoginRequest("a b@example.com", "x")));
        assertEquals(Set.of("email"), invalidFields(new LoginRequest("\u212A@example.com", "x")));
        String label = "b".repeat(63);
        String maxEmail = "a@" + label + "." + label + "." + label + "." + "c".repeat(60);
        assertTrue(invalidFields(new LoginRequest(maxEmail, "x")).isEmpty());
        assertEquals(Set.of("email"), invalidFields(new LoginRequest(maxEmail + "c", "x")));
    }

    @Test
    void permitsShortAndWhitespaceOnlyPasswordsForVerification() {
        assertTrue(invalidFields(new LoginRequest(EMAIL, "x")).isEmpty());
        assertTrue(invalidFields(new LoginRequest(EMAIL, " \t ")).isEmpty());
    }

    @Test
    void enforcesUtf8ByteLimit() {
        String emoji = Character.toString(0x1F512);
        assertTrue(invalidFields(new LoginRequest(EMAIL, emoji.repeat(18))).isEmpty());
        assertEquals(Set.of("passwordValid"), invalidFields(new LoginRequest(EMAIL, emoji.repeat(18) + "x")));
        assertTrue(invalidFields(new LoginRequest(EMAIL, "a".repeat(72))).isEmpty());
        assertEquals(Set.of("passwordValid"), invalidFields(new LoginRequest(EMAIL, "a".repeat(73))));
    }

    @Test
    void rejectsMalformedUnicodeAndNul() {
        for (String password : new String[] {"a\0b", "a\uD800", "a\uDC00"}) {
            assertEquals(Set.of("passwordValid"), invalidFields(new LoginRequest(EMAIL, password)));
        }
    }

    private Set<String> invalidFields(LoginRequest request) {
        return VALIDATORS.getValidator().validate(request).stream()
                .map(violation -> violation.getPropertyPath().toString())
                .collect(Collectors.toSet());
    }
}
