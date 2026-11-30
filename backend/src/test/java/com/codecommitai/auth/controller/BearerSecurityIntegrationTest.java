package com.codecommitai.auth.controller;

import com.codecommitai.auth.dto.LoginResponse;
import com.codecommitai.auth.repository.UserRepository;
import com.codecommitai.support.PostgresIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.json.JsonMapper;

import java.util.Map;
import java.util.UUID;

import static org.hamcrest.Matchers.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@AutoConfigureMockMvc
@TestPropertySource(properties = {"management.endpoint.health.show-details=always",
        "management.endpoint.health.show-components=always"})
class BearerSecurityIntegrationTest extends PostgresIntegrationTest {

    private static final String PASSWORD = "  synthetic C5 passphrase  ";
    private static final String ME = "/api/v1/auth/me";
    private final JsonMapper json = JsonMapper.builder().build();

    @Autowired private MockMvc mvc;
    @Autowired private UserRepository users;

    @Test
    void publicHealthHasOnlyStatus() throws Exception {
        mvc.perform(get("/actuator/health")).andExpect(status().isOk())
                .andExpect(content().json("{\"status\":\"UP\"}", org.springframework.test.json.JsonCompareMode.STRICT));
        mvc.perform(get("/actuator/env")).andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON));
    }

    @Test
    void realTokensDoNotCarryIdentityAcrossRequestsAndStopWorkingAfterAccountChanges() throws Exception {
        var first = registerAndLogin();
        var second = registerAndLogin();
        String hash = users.findById(first.id()).orElseThrow().getPasswordHash();
        assertMe(first);
        assertMe(second);
        assertMe(first);
        mvc.perform(get(ME)).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/repositories").header(HttpHeaders.AUTHORIZATION, first.bearer()))
                .andExpect(status().isOk()).andExpect(content().json("[]"));
        assertTrue(hash.equals(users.findById(first.id()).orElseThrow().getPasswordHash()), "Stored hash changed");

        assertEquals(1, db.update("update users set enabled = false where id = ?", first.id()));
        assertRejected(first);
        assertMe(second);
        assertEquals(1, db.update("delete from users where id = ?", second.id()));
        assertRejected(second);
    }

    private void assertMe(Account account) throws Exception {
        var result = mvc.perform(get(ME).header(HttpHeaders.AUTHORIZATION, account.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(account.id().toString()))
                .andExpect(jsonPath("$.email").value(account.email()))
                .andExpect(jsonPath("$.role").value("USER"))
                .andExpect(jsonPath("$.passwordHash").doesNotExist())
                .andExpect(content().string(not(containsString(account.bearer().substring(7)))))
                .andExpect(header().doesNotExist(HttpHeaders.SET_COOKIE))
                .andReturn();
        assertNull(result.getRequest().getSession(false));
    }

    private void assertRejected(Account account) throws Exception {
        mvc.perform(get(ME).header(HttpHeaders.AUTHORIZATION, account.bearer()))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, "Bearer error=\"invalid_token\""))
                .andExpect(jsonPath("$.message").value("Authentication required"));
    }

    private Account registerAndLogin() throws Exception {
        String email = UUID.randomUUID() + "@example.com";
        String registration = mvc.perform(post("/api/v1/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("email", email, "displayName", "Fixture", "password", PASSWORD))))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        UUID id = UUID.fromString(json.readTree(registration).get("id").asString());
        var login = mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("email", email, "password", PASSWORD))))
                .andExpect(status().isOk()).andExpect(header().doesNotExist(HttpHeaders.SET_COOKIE))
                .andReturn();
        assertNull(login.getRequest().getSession(false));
        String token = json.readValue(login.getResponse().getContentAsString(), LoginResponse.class).accessToken();
        return new Account(id, email, "Bearer " + token);
    }

    private record Account(UUID id, String email, String bearer) {
    }
}
