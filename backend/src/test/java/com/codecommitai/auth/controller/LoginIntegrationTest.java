package com.codecommitai.auth.controller;

import com.codecommitai.auth.dto.LoginResponse;
import com.codecommitai.auth.repository.UserRepository;
import com.codecommitai.exception.GlobalExceptionHandler;
import com.codecommitai.support.PostgresIntegrationTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import tools.jackson.databind.json.JsonMapper;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class LoginIntegrationTest extends PostgresIntegrationTest {

    private static final String PASSWORD = "  synthetic original passphrase  ";
    private final JsonMapper json = JsonMapper.builder().build();

    @Autowired private AuthController controller;
    @Autowired private GlobalExceptionHandler errors;
    @Autowired private UserRepository users;
    @Autowired private JwtDecoder decoder;
    private MockMvc http;

    @BeforeEach
    void configureMvc() {
        http = MockMvcBuilders.standaloneSetup(controller).setControllerAdvice(errors).build();
    }

    @Test
    void registersThenAuthenticatesAndVerifiesIssuedTokensWithoutMutatingStoredHash() throws Exception {
        String email = newEmail();
        UUID id = register(email);
        String hash = users.findByEmail(email).orElseThrow().getPasswordHash();
        for (String identifier : List.of(" " + email.toUpperCase(Locale.ROOT) + " ", email)) {
            var payload = Map.of("email", identifier, "password", PASSWORD,
                    "role", "ADMIN", "id", UUID.randomUUID().toString());
            Instant before = Instant.now().truncatedTo(java.time.temporal.ChronoUnit.SECONDS);
            String body = request("/login", payload)
                    .andExpect(status().isOk())
                    .andExpect(header().string("Cache-Control", "no-store"))
                    .andExpect(content().string(not(containsString(PASSWORD))))
                    .andExpect(content().string(not(containsString(hash))))
                    .andReturn().getResponse().getContentAsString();
            assertEquals(3, json.readTree(body).size());
            var response = json.readValue(body, LoginResponse.class);
            assertEquals("Bearer", response.tokenType());
            assertEquals(900, response.expiresIn());
            var token = decoder.decode(response.accessToken());
            assertEquals("HS256", token.getHeaders().get("alg"));
            assertEquals(id.toString(), token.getSubject());
            assertEquals("codecommit-ai", token.getClaimAsString("iss"));
            assertEquals(List.of("codecommit-ai-api"), token.getAudience());
            assertEquals("USER", token.getClaimAsString("role"));
            assertEquals(Set.of("iss", "aud", "sub", "iat", "exp", "role"), token.getClaims().keySet());
            assertFalse(token.getIssuedAt().isBefore(before));
            assertEquals(900, Duration.between(token.getIssuedAt(), token.getExpiresAt()).toSeconds());
            assertTrue(token.getExpiresAt().isAfter(Instant.now()));
        }
        assertTrue(hash.equals(users.findByEmail(email).orElseThrow().getPasswordHash()), "Stored hash changed");
    }

    @Test
    void wrongUnknownAndDisabledAccountsHaveTheSameSanitizedResponseWithoutTokens() throws Exception {
        String enabled = newEmail();
        String disabled = newEmail();
        register(enabled);
        UUID disabledId = register(disabled);
        assertEquals(1, db.update("update users set enabled = false where id = ?", disabledId));

        Map<?, ?> common = null;
        for (Map<String, String> attempt : List.of(Map.of("email", enabled, "password", PASSWORD.strip()),
                Map.of("email", newEmail(), "password", PASSWORD), Map.of("email", disabled, "password", PASSWORD))) {
            String body = request("/login", attempt)
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.message").value("Invalid credentials"))
                    .andExpect(jsonPath("$.accessToken").doesNotExist())
                    .andExpect(content().string(not(containsString(PASSWORD.strip()))))
                    .andReturn().getResponse().getContentAsString();
            var fields = new java.util.HashMap<>(json.readValue(body, Map.class));
            fields.remove("timestamp");
            if (common == null) {
                common = fields;
            } else {
                assertEquals(common, fields);
            }
        }
    }

    private UUID register(String email) throws Exception {
        String body = request("/register", Map.of("email", email, "password", PASSWORD, "displayName", "Fixture"))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.passwordHash").doesNotExist())
                .andReturn().getResponse().getContentAsString();
        return UUID.fromString(json.readTree(body).get("id").asString());
    }

    private ResultActions request(String path, Map<String, String> body) throws Exception {
        return http.perform(post("/api/v1/auth" + path).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(body)));
    }

    private String newEmail() {
        return UUID.randomUUID() + "@example.com";
    }
}
