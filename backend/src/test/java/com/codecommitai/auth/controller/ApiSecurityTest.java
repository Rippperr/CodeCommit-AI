package com.codecommitai.auth.controller;

import com.codecommitai.auth.config.ApiSecurityConfiguration;
import com.codecommitai.auth.config.JwtConfiguration;
import com.codecommitai.auth.dto.AuthenticatedUser;
import com.codecommitai.auth.dto.LoginRequest;
import com.codecommitai.auth.dto.UserResponse;
import com.codecommitai.auth.entity.User;
import com.codecommitai.auth.enums.Role;
import com.codecommitai.auth.repository.UserRepository;
import com.codecommitai.auth.security.SecurityErrorHandler;
import com.codecommitai.auth.service.AuthService;
import com.codecommitai.auth.service.AuthenticationService;
import com.codecommitai.auth.service.JwtService;
import com.codecommitai.exception.DuplicateResourceException;
import com.codecommitai.exception.GlobalExceptionHandler;
import com.codecommitai.exception.InvalidCredentialsException;
import jakarta.servlet.DispatcherType;
import jakarta.servlet.Filter;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextImpl;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.security.oauth2.server.resource.web.OAuth2ProtectedResourceMetadataFilter;
import org.springframework.security.oauth2.server.resource.web.authentication.BearerTokenAuthenticationFilter;
import org.springframework.security.web.FilterChainProxy;
import org.springframework.security.web.access.ExceptionTranslationFilter;
import org.springframework.security.web.access.intercept.AuthorizationFilter;
import org.springframework.security.web.authentication.AnonymousAuthenticationFilter;
import org.springframework.security.web.authentication.AuthenticationFilter;
import org.springframework.security.web.context.SecurityContextHolderFilter;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.filter.CorsFilter;

import javax.crypto.spec.SecretKeySpec;
import java.time.Instant;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;

import static org.hamcrest.Matchers.*;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(AuthController.class)
@Import({ApiSecurityConfiguration.class, SecurityErrorHandler.class,
        JwtConfiguration.class, JwtService.class, GlobalExceptionHandler.class})
class ApiSecurityTest {

    private static final UUID USER_ID = UUID.fromString("12345678-1234-4321-8765-123456789abc");
    private static final String EMAIL = "fixture@example.com";
    private static final String PASSWORD = "  synthetic passphrase  ";
    private static final String LOGIN = """
            {"email":" FIXTURE@EXAMPLE.COM ","password":"  synthetic passphrase  "}
            """;
    private static final String ME = "/api/v1/auth/me";
    private static final String ORIGIN = "http://localhost:5173";

    @Autowired private MockMvc mvc;
    @Autowired private JwtEncoder encoder;
    @Autowired private JwtService jwt;
    @Autowired private WebApplicationContext web;
    @Autowired @Qualifier("springSecurityFilterChain") private Filter springSecurity;
    @MockitoBean private UserRepository users;
    @MockitoBean private AuthService registration;
    @MockitoBean private AuthenticationService authentication;

    @Test
    void standardBearerFilterKeepsFrameworkOrderWithoutMetadataOrDpopFilters() {
        var chain = ((FilterChainProxy) springSecurity).getFilters(ME);
        assertThatFilterOrder(chain, SecurityContextHolderFilter.class, CorsFilter.class,
                BearerTokenAuthenticationFilter.class, AnonymousAuthenticationFilter.class,
                ExceptionTranslationFilter.class, AuthorizationFilter.class);
        org.junit.jupiter.api.Assertions.assertFalse(chain.stream()
                .anyMatch(filter -> filter instanceof OAuth2ProtectedResourceMetadataFilter
                        || filter instanceof AuthenticationFilter));
    }

    @Test
    void dpopCredentialsAndSenderConstrainedBearerTokensCannotAuthenticate() throws Exception {
        String token = jwt.issue(identity()).accessToken();
        mvc.perform(get(ME).header(HttpHeaders.AUTHORIZATION, "DPoP " + token).header("DPoP", "synthetic-proof"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, "Bearer"));
        String boundToken = issue(encoder, claims -> claims.claim("cnf", Map.of("jkt", "synthetic-thumbprint")));
        mvc.perform(get(ME).header(HttpHeaders.AUTHORIZATION, "Bearer " + boundToken))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, "Bearer error=\"invalid_token\""));
        verifyNoInteractions(users);
    }

    private void assertThatFilterOrder(List<Filter> chain, Class<?>... expected) {
        var filterTypes = chain.stream().map(Object::getClass).toList();
        for (int i = 0, previous = -1; i < expected.length; i++) {
            int current = filterTypes.indexOf(expected[i]);
            org.junit.jupiter.api.Assertions.assertTrue(current > previous,
                    "Missing or out-of-order filter: " + expected[i].getSimpleName());
            previous = current;
        }
    }

    @Test
    void credentialEndpointsArePublicAndKeepTheirStatusContracts() throws Exception {
        var response = response();
        when(registration.register(any())).thenReturn(response).thenThrow(new DuplicateResourceException("duplicate"));
        when(authentication.authenticate(new LoginRequest(EMAIL, PASSWORD)))
                .thenReturn(identity()).thenThrow(new InvalidCredentialsException());
        String registrationBody = """
                {"email":"fixture@example.com","displayName":"Fixture","password":"  synthetic passphrase  "}
                """;
        mvc.perform(post("/api/v1/auth/register").contentType(MediaType.APPLICATION_JSON).content(registrationBody))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.id").value(USER_ID.toString()));
        mvc.perform(post("/api/v1/auth/register").contentType(MediaType.APPLICATION_JSON).content(registrationBody))
                .andExpect(status().isConflict());
        var login = mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON).content(LOGIN))
                .andExpect(status().isOk()).andExpect(jsonPath("$.tokenType").value("Bearer"))
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
                .andExpect(header().doesNotExist(HttpHeaders.SET_COOKIE))
                .andReturn();
        assertNull(login.getRequest().getSession(false));
        mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON).content(LOGIN))
                .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.message").value("Invalid credentials"));
        mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.validationErrors.password").exists());
    }

    @Test
    void bearerAuthenticationIsStatelessAndMeUsesOneLiveLookupPerRequest() throws Exception {
        allowAccount();
        String token = jwt.issue(identity()).accessToken();
        for (int i = 0; i < 2; i++) {
            var response = mvc.perform(get(ME).header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.id").value(USER_ID.toString()))
                    .andExpect(jsonPath("$.email").value(EMAIL)).andExpect(jsonPath("$.displayName").value("Fixture"))
                    .andExpect(jsonPath("$.role").value("USER")).andExpect(jsonPath("$.createdAt").exists())
                    .andExpect(jsonPath("$.passwordHash").doesNotExist()).andExpect(jsonPath("$.accessToken").doesNotExist())
                    .andExpect(content().string(not(containsString(token))))
                    .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
                    .andExpect(header().doesNotExist(HttpHeaders.SET_COOKIE)).andReturn();
            assertNull(response.getRequest().getSession(false));
        }
        var session = new MockHttpSession();
        session.setAttribute(HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY,
                new SecurityContextImpl(UsernamePasswordAuthenticationToken.authenticated("obsolete", null, List.of())));
        mvc.perform(get(ME).session(session)).andExpect(status().isUnauthorized())
                .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, "Bearer"));
        mvc.perform(get(ME)).andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, "Bearer"))
                .andExpect(header().doesNotExist(HttpHeaders.SET_COOKIE));
        verify(users, times(2)).findById(USER_ID);
    }

    @Test
    void invalidTokensAreRejectedBeforeAccountLookup() throws Exception {
        String valid = jwt.issue(identity()).accessToken();
        int signatureStart = valid.lastIndexOf('.') + 1;
        char replacement = valid.charAt(signatureStart) == 'A' ? 'B' : 'A';
        String tampered = valid.substring(0, signatureStart) + replacement + valid.substring(signatureStart + 1);
        var wrongKey = NimbusJwtEncoder.withSecretKey(new SecretKeySpec(new byte[32], "HmacSHA256"))
                .algorithm(MacAlgorithm.HS256).build();
        for (String token : List.of(tampered, issue(wrongKey, claims -> {}),
                issue(encoder, claims -> claims.issuedAt(Instant.now().minusSeconds(100))
                        .expiresAt(Instant.now().minusSeconds(1))),
                issue(encoder, claims -> claims.issuer("wrong-issuer")),
                issue(encoder, claims -> claims.audience(List.of("wrong-audience"))),
                issue(encoder, claims -> claims.subject("not-a-uuid")),
                issue(encoder, claims -> claims.claim("role", "ADMIN")), "malformed token")) {
            mvc.perform(get(ME).header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                    .andExpect(status().isUnauthorized())
                    .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                    .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, "Bearer error=\"invalid_token\""))
                    .andExpect(jsonPath("$.message").value("Authentication required"))
                    .andExpect(content().string(not(containsString(token))));
        }
        verifyNoInteractions(users);
    }

    @Test
    void invalidAccountAndInfrastructureFailuresRemainDistinct() throws Exception {
        var disabled = mock(User.class);
        when(disabled.getId()).thenReturn(USER_ID);
        when(users.findById(USER_ID)).thenReturn(Optional.empty()).thenReturn(Optional.of(disabled))
                .thenThrow(new DataAccessResourceFailureException("private SQL detail"));
        String token = jwt.issue(identity()).accessToken();
        for (int i = 0; i < 2; i++) {
            mvc.perform(get(ME).header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                    .andExpect(status().isUnauthorized())
                    .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, "Bearer error=\"invalid_token\""))
                    .andExpect(jsonPath("$.message").value("Authentication required"));
        }
        mvc.perform(get(ME).header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isInternalServerError())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(header().doesNotExist(HttpHeaders.WWW_AUTHENTICATE))
                .andExpect(jsonPath("$.message").value("Request could not be completed"))
                .andExpect(content().string(not(containsString("private SQL detail"))))
                .andExpect(content().string(not(containsString(token))));
    }

    @Test
    void unmatchedSensitiveAndFrameworkRoutesStayLockedDown() throws Exception {
        allowAccount();
        String bearer = "Bearer " + jwt.issue(identity()).accessToken();
        for (String path : List.of("/api/v1/repositories", "/api/v1/repositories/" + USER_ID,
                "/api/v1/github/repositories/owner/name",
                "/api/v1/indexing/jobs/" + USER_ID, "/api/v1/search", "/actuator/env",
                "/actuator/health/db", "/actuator", "/api/v1/auth/login", "/api/v1/auth/register",
                "/api/v1/auth/me/", "/login", "/logout", "/error", "/unknown", "/.well-known/oauth-protected-resource")) {
            mvc.perform(get(path)).andExpect(status().isUnauthorized());
            mvc.perform(get(path).header(HttpHeaders.AUTHORIZATION, bearer))
                    .andExpect(status().isForbidden()).andExpect(jsonPath("$.message").value("Access denied"));
        }
        for (String path : List.of("/api/v1/repositories", "/api/v1/github/repositories/import",
                "/api/v1/repositories/" + USER_ID + "/search",
                "/api/v1/repositories/" + USER_ID + "/chat", "/api/v1/repositories/" + USER_ID + "/embeddings",
                ME, "/actuator/health")) {
            mvc.perform(post(path).header(HttpHeaders.AUTHORIZATION, bearer)).andExpect(status().isForbidden());
        }
        mvc.perform(get(ME).header(HttpHeaders.AUTHORIZATION, "Basic dXNlcjpwYXNz"))
                .andExpect(status().isUnauthorized()).andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, "Bearer"));
        mvc.perform(get(ME + ";unexpected")).andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON));
    }

    @Test
    void errorAndForwardDispatchesCannotReachController() throws Exception {
        allowAccount();
        String bearer = "Bearer " + jwt.issue(identity()).accessToken();
        // Match Boot's servlet registration, which applies the real security filter to every dispatcher type.
        MockMvc dispatches = MockMvcBuilders.webAppContextSetup(web)
                .addFilter(springSecurity, "springSecurityFilterChain", Map.of(), EnumSet.allOf(DispatcherType.class), "/*")
                .build();
        for (DispatcherType type : List.of(DispatcherType.ERROR, DispatcherType.FORWARD)) {
            org.springframework.test.web.servlet.request.RequestPostProcessor dispatch = request -> {
                request.setDispatcherType(type);
                return request;
            };
            dispatches.perform(get(ME).with(dispatch)).andExpect(status().isUnauthorized())
                    .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON));
            dispatches.perform(get(ME).header(HttpHeaders.AUTHORIZATION, bearer).with(dispatch))
                    .andExpect(status().isForbidden()).andExpect(jsonPath("$.message").value("Access denied"));
        }
    }

    @Test
    void corsAcceptsOnlyConfiguredOriginsAndRealPreflights() throws Exception {
        mvc.perform(options(ME).header(HttpHeaders.ORIGIN, ORIGIN)
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "GET")
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_HEADERS, "Authorization,Content-Type"))
                .andExpect(status().isOk()).andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, ORIGIN))
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_HEADERS, containsString("Authorization")))
                .andExpect(header().doesNotExist(HttpHeaders.ACCESS_CONTROL_ALLOW_CREDENTIALS));
        mvc.perform(options(ME)).andExpect(status().isUnauthorized());
        mvc.perform(options(ME).header(HttpHeaders.ORIGIN, "https://unapproved.example")
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "GET"))
                .andExpect(status().isForbidden()).andExpect(header().doesNotExist(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN));
        mvc.perform(get(ME).header(HttpHeaders.ORIGIN, "https://unapproved.example"))
                .andExpect(status().isForbidden()).andExpect(header().doesNotExist(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN));
        mvc.perform(options(ME).header(HttpHeaders.ORIGIN, ORIGIN)
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "DELETE"))
                .andExpect(status().isForbidden());
        verifyNoInteractions(users);
    }

    private void allowAccount() {
        var user = mock(User.class);
        when(user.getId()).thenReturn(USER_ID);
        when(user.getEmail()).thenReturn(EMAIL);
        when(user.getDisplayName()).thenReturn("Fixture");
        when(user.getRole()).thenReturn(Role.USER);
        when(user.isEnabled()).thenReturn(true);
        when(user.getCreatedAt()).thenReturn(response().createdAt());
        when(users.findById(USER_ID)).thenReturn(Optional.of(user));
    }

    private UserResponse response() {
        return new UserResponse(USER_ID, "Fixture", EMAIL, Role.USER, Instant.parse("2026-01-01T00:00:00Z"));
    }

    private AuthenticatedUser identity() {
        return new AuthenticatedUser(USER_ID, EMAIL, Role.USER);
    }

    private String issue(JwtEncoder encoder, Consumer<JwtClaimsSet.Builder> customize) {
        Instant now = Instant.now();
        var claims = JwtClaimsSet.builder().issuer("codecommit-ai").audience(List.of("codecommit-ai-api"))
                .subject(USER_ID.toString()).claim("role", "USER").issuedAt(now).expiresAt(now.plusSeconds(900));
        customize.accept(claims);
        return encoder.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(),
                claims.build())).getTokenValue();
    }
}
