package com.codecommitai.security.source;

import org.junit.jupiter.api.Test;

import java.util.Map;

import static com.codecommitai.security.source.SecretDetector.Category.*;
import static org.junit.jupiter.api.Assertions.*;

class SecretDetectorTest {
    @Test
    void recognizesRepresentativeNonfunctionalFormatsWithoutReturningTheirValues() {
        var examples = Map.of(
                GITHUB_TOKEN, "ghp_" + "Z".repeat(36),
                AWS_ACCESS_KEY, "ASIA" + "Z".repeat(16),
                GOOGLE_API_KEY, "AIza" + "Z".repeat(35),
                PRIVATE_KEY, "{\"private_key\":\"-----BEGIN PRIVATE KEY-----\\nNOT A KEY\\n-----END PRIVATE KEY-----\"}",
                CONNECTION_CREDENTIAL, "postgresql://fixture:synthetic-url-value@localhost/db",
                CREDENTIAL_ASSIGNMENT, "password=\"synthetic-assignment-value\"",
                BEARER, "Authorization: Bearer " + "z".repeat(25),
                JWT, "eyJ" + "z".repeat(12) + "." + "z".repeat(14) + "." + "z".repeat(20));
        examples.forEach((category, text) -> {
            var result = SecretDetector.detect(text);
            assertTrue(result.contains(category));
            assertEquals(result, SecretDetector.detect(text));
            assertFalse(result.toString().contains(text));
        });
        assertTrue(SecretDetector.detect("aws_secret_access_key=synthetic-value-only").contains(CREDENTIAL_ASSIGNMENT));
        assertTrue(SecretDetector.detect("apiKey: synthetic-value-only").contains(CREDENTIAL_ASSIGNMENT));
        assertTrue(SecretDetector.detect("access_token: synthetic-value-only").contains(CREDENTIAL_ASSIGNMENT));
        assertTrue(SecretDetector.detect("Authorization: Bearer dummy-test").contains(BEARER));
        assertTrue(SecretDetector.detect("password=" + "f".repeat(257)).contains(CREDENTIAL_ASSIGNMENT));
    }

    @Test
    void permitsEnvironmentReferencesIdentifiersPublicKeysAndExplicitPlaceholders() {
        assertTrue(SecretDetector.detect("""
                String password = System.getenv("API_KEY");
                const apiKey = process.env.API_KEY;
                password: ${DATABASE_PASSWORD}
                api-key: "${GEMINI_API_KEY:}"
                access-token: "replace-me"
                -----BEGIN PUBLIC KEY-----
                sample
                -----END PUBLIC KEY-----
                """).isEmpty());
    }

    @Test
    void completeTextFindsMultilinePrivateMaterialAndInputFailureIsGeneric() {
        String text = "prefix".repeat(10_000) + "\r\n-----BEGIN OPENSSH PRIVATE KEY-----\r\nnonfunctional\r\n";
        assertTrue(SecretDetector.detect(text).contains(PRIVATE_KEY));
        var error = assertThrows(IllegalArgumentException.class, () -> SensitiveSourcePolicy.requireUserText(text));
        assertEquals("Input rejected by sensitive content policy", error.getMessage());
        assertNull(error.getCause());
    }

    @Test
    void placeholderExemptionsRequireACompleteValue() {
        for (String text : new String[]{
                "password=\"replace-me'fixture-suffix\"",
                "password='replace-me\"fixture-suffix'",
                "password=\"process.env.API_KEY\"",
                "password=\"false\"",
                "password=\"replace-me\" + \"fixture-suffix\"",
                "password=process.env.API_KEY ?? \"fixture-suffix\"",
                "password=process.env." + "A".repeat(260) + "-fixture-suffix",
                "password=\"replace-me"
        }) {
            assertTrue(SecretDetector.detect(text).contains(CREDENTIAL_ASSIGNMENT));
        }
    }

    @Test
    void recognizesLiteralPropertyPunctuationAndEscapedQuotedValues() {
        assertTrue(SecretDetector.detect("spring.datasource.password=fixture;value").contains(CREDENTIAL_ASSIGNMENT));
        assertTrue(SecretDetector.detect("spring.datasource.password=;fixture").contains(CREDENTIAL_ASSIGNMENT));
        assertTrue(SecretDetector.detect("password=replace-me#fixture").contains(CREDENTIAL_ASSIGNMENT));
        assertTrue(SecretDetector.detect("spring.datasource.password=replace-me #fixture").contains(CREDENTIAL_ASSIGNMENT));
        assertTrue(SecretDetector.detect("password=\"replace-me\\\"fixture\"").contains(CREDENTIAL_ASSIGNMENT));
        assertTrue(SecretDetector.detect("spring.datasource.password=${DATABASE_PASSWORD}\n"
                + "password: ${DATABASE_PASSWORD} # template").isEmpty());
    }
}
