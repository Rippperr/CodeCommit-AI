package com.codecommitai.auth.controller;

import com.codecommitai.auth.dto.AuthenticatedUser;
import com.codecommitai.auth.dto.LoginRequest;
import com.codecommitai.auth.dto.LoginResponse;
import com.codecommitai.auth.dto.RegisterRequest;
import com.codecommitai.auth.dto.UserResponse;
import com.codecommitai.auth.enums.Role;
import com.codecommitai.auth.service.AuthService;
import com.codecommitai.auth.service.AuthenticationService;
import com.codecommitai.auth.service.JwtService;
import com.codecommitai.exception.DuplicateResourceException;
import com.codecommitai.exception.GlobalExceptionHandler;
import com.codecommitai.exception.InvalidCredentialsException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.Instant;
import java.util.UUID;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class AuthControllerTest {

    private static final String PASSWORD = "  original passphrase  ";
    private static final String VALID_BODY = """
            {"displayName":" Ada ","email":" ADA+CODE@EXAMPLE.COM ","password":"  original passphrase  "}
            """;
    private static final UserResponse CREATED_USER = new UserResponse(
            UUID.fromString("99b4d977-3090-4a83-8ab6-fa085985f442"), "Ada",
            "ada+code@example.com", Role.USER, Instant.parse("2026-01-01T00:00:00Z"));

    private final AuthService authService = mock(AuthService.class);
    private final AuthenticationService authenticationService = mock(AuthenticationService.class);
    private final JwtService jwtService = mock(JwtService.class);
    private static final String LOGIN = """
            {"email":" ADA+CODE@EXAMPLE.COM ","password":"  original passphrase  "}
            """;
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.standaloneSetup(new AuthController(authService, authenticationService, jwtService))
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @Test
    void loginUsesTrustedIdentityAndExactPasswordAndDisablesCaching() throws Exception {
        var identity = new AuthenticatedUser(CREATED_USER.id(), CREATED_USER.email(), Role.USER);
        when(authenticationService.authenticate(any(LoginRequest.class))).thenReturn(identity);
        when(jwtService.issue(identity)).thenReturn(new LoginResponse("synthetic-response-token", "Bearer", 900));

        login("""
                {"email":" ADA+CODE@EXAMPLE.COM ","password":"  original passphrase  ",
                 "id":"client-id","role":"ADMIN","sub":"client-subject","passwordHash":"client-hash"}
                """).andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(content().json("""
                        {"accessToken":"synthetic-response-token","tokenType":"Bearer","expiresIn":900}
                        """, org.springframework.test.json.JsonCompareMode.STRICT));

        var ordered = inOrder(authenticationService, jwtService);
        ordered.verify(authenticationService).authenticate(new LoginRequest(CREATED_USER.email(), PASSWORD));
        ordered.verify(jwtService).issue(identity);
        verifyNoInteractions(authService);
    }

    @Test
    void loginRejectsInvalidInputAndMalformedJsonBeforeAuthentication() throws Exception {
        login("{}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.validationErrors.email").exists())
                .andExpect(jsonPath("$.validationErrors.password").exists())
                .andExpect(jsonPath("$.validationErrors.passwordValid").doesNotExist());
        login(LOGIN.replace(PASSWORD, "x".repeat(73))).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.validationErrors.password").exists())
                .andExpect(content().string(not(containsString("x".repeat(73)))));
        login("{\"password\":\"malformed-secret\"").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Invalid request"))
                .andExpect(content().string(not(containsString("malformed-secret"))));
        verifyNoInteractions(authenticationService, jwtService);
    }

    @Test
    void loginMapsCredentialAndInfrastructureFailuresWithoutIssuingToken() throws Exception {
        when(authenticationService.authenticate(any(LoginRequest.class)))
                .thenThrow(new InvalidCredentialsException())
                .thenThrow(new DataIntegrityViolationException("synthetic SQL and hash"));
        login(LOGIN).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("Invalid credentials"))
                .andExpect(jsonPath("$.accessToken").doesNotExist());
        login(LOGIN).andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.message").value("Request could not be completed"))
                .andExpect(content().string(not(containsString("synthetic SQL and hash"))))
                .andExpect(content().string(not(containsString(PASSWORD))))
                .andExpect(jsonPath("$.accessToken").doesNotExist())
                .andExpect(jsonPath("$.trace").doesNotExist());
        verifyNoInteractions(jwtService);
    }

    private ResultActions login(String json) throws Exception {
        return mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON).content(json));
    }

    @Test
    void createsUserWithSafeResponseAndPreservesPasswordForService() throws Exception {
        when(authService.register(any(RegisterRequest.class))).thenReturn(CREATED_USER);

        expectCreated(register(VALID_BODY));

        verify(authService).register(new RegisterRequest("Ada", "ada+code@example.com", PASSWORD));
    }

    @Test
    void clientCannotSupplyAccountIdentityOrPrivileges() throws Exception {
        when(authService.register(any(RegisterRequest.class))).thenReturn(CREATED_USER);

        expectCreated(register("""
                {"displayName":"Ada","email":"ada+code@example.com","password":"  original passphrase  ",
                 "role":"ADMIN","enabled":false,"id":"5c39e174-0881-4cbc-acb1-5165927915ce",
                 "createdAt":"2000-01-01T00:00:00Z","passwordHash":"CLIENT_SUPPLIED_HASH"}
                """)).andExpect(content().string(not(containsString("CLIENT_SUPPLIED_HASH"))))
                .andExpect(content().string(not(containsString("2000-01-01"))));

        verify(authService).register(new RegisterRequest("Ada", "ada+code@example.com", PASSWORD));
    }

    @Test
    void invalidEmailReturns400BeforeRegistration() throws Exception {
        register(VALID_BODY.replace("ADA+CODE@EXAMPLE.COM", "invalid address"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.validationErrors.email").exists())
                .andExpect(content().string(not(containsString(PASSWORD))));
        verifyNoInteractions(authService);
    }

    @Test
    void invalidPasswordUsesPublicFieldNameWithoutRejectedValue() throws Exception {
        register(VALID_BODY.replace(PASSWORD, "short-secret"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.validationErrors.password").isString())
                .andExpect(jsonPath("$.validationErrors.passwordValid").doesNotExist())
                .andExpect(content().string(not(containsString("short-secret"))));
        verifyNoInteractions(authService);
    }

    @Test
    void missingRequiredFieldsReturn400() throws Exception {
        register("{}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.validationErrors.displayName").exists())
                .andExpect(jsonPath("$.validationErrors.email").exists())
                .andExpect(jsonPath("$.validationErrors.password").exists());
        verifyNoInteractions(authService);
    }

    @Test
    void malformedJsonReturnsSanitized400() throws Exception {
        register("{\"password\":\"MALFORMED_SECRET\"")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Invalid request"))
                .andExpect(content().string(not(containsString("MALFORMED_SECRET"))))
                .andExpect(jsonPath("$.trace").doesNotExist());
        verifyNoInteractions(authService);
    }

    @Test
    void duplicateRegistrationReturnsSanitized409() throws Exception {
        when(authService.register(any(RegisterRequest.class)))
                .thenThrow(new DuplicateResourceException("internal duplicate detail"));
        register(VALID_BODY)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("Resource already exists"))
                .andExpect(content().string(not(containsString("internal duplicate detail"))))
                .andExpect(content().string(not(containsString(PASSWORD))));
    }

    @Test
    void unexpectedFailureReturnsSanitized500() throws Exception {
        when(authService.register(any(RegisterRequest.class)))
                .thenThrow(new DataIntegrityViolationException("INSERT INTO users; password_hash=SYNTHETIC_HASH"));
        register(VALID_BODY)
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.message").value("Request could not be completed"))
                .andExpect(jsonPath("$.trace").doesNotExist())
                .andExpect(content().string(not(containsString("SYNTHETIC_HASH"))))
                .andExpect(content().string(not(containsString("INSERT INTO"))))
                .andExpect(content().string(not(containsString(PASSWORD))));
    }

    private ResultActions register(String body) throws Exception {
        return mvc.perform(post("/api/v1/auth/register").contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private ResultActions expectCreated(ResultActions result) throws Exception {
        return result.andExpect(status().isCreated())
                .andExpect(content().json("""
                        {"id":"99b4d977-3090-4a83-8ab6-fa085985f442","displayName":"Ada",
                         "email":"ada+code@example.com","role":"USER","createdAt":"2026-01-01T00:00:00Z"}
                        """, org.springframework.test.json.JsonCompareMode.STRICT))
                .andExpect(content().string(not(containsString(PASSWORD))));
    }
}
