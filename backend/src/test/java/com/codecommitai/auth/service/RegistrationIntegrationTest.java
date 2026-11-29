package com.codecommitai.auth.service;

import com.codecommitai.auth.dto.RegisterRequest;
import com.codecommitai.auth.dto.UserResponse;
import com.codecommitai.auth.enums.Role;
import com.codecommitai.auth.repository.UserRepository;
import com.codecommitai.exception.DuplicateResourceException;
import com.codecommitai.exception.InvalidRequestException;
import com.codecommitai.support.PostgresIntegrationTest;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.doAnswer;

class RegistrationIntegrationTest extends PostgresIntegrationTest {

    private static final String PASSWORD = "  sample integration passphrase  ";
    private static final String DUPLICATE_MESSAGE = "An account with this email already exists";

    @Autowired private AuthService authService;
    @Autowired private UserRepository users;
    @Autowired private Flyway flyway;
    @Autowired private TransactionTemplate transactions;
    @MockitoSpyBean private PasswordEncoder encoder;

    @Test
    void freshMigrationAndHibernateMappingSupportRealRegistration() {
        // Starting the inherited context also validates the User mapping against the migrated schema.
        assertEquals("5", flyway.info().current().getVersion().getVersion());
        String email = newEmail();
        var response = authService.register(request(" " + email.toUpperCase(Locale.ROOT) + " ", PASSWORD));

        assertTrue(users.existsByEmail(email));
        var persisted = users.findByEmail(email).orElseThrow();
        assertNotNull(persisted.getId());
        assertEquals(email, persisted.getEmail());
        assertEquals("Ada", persisted.getDisplayName());
        assertEquals(Role.USER, persisted.getRole());
        assertTrue(persisted.isEnabled());
        assertNotNull(persisted.getCreatedAt());
        assertEquals(persisted.getCreatedAt(), persisted.getUpdatedAt());

        String hash = persisted.getPasswordHash();
        assertTrue(hash.matches("\\$2[aby]\\$12\\$[./A-Za-z0-9]{53}"));
        assertTrue(encoder.matches(PASSWORD, hash));
        assertFalse(encoder.matches(PASSWORD.strip(), hash));

        assertEquals(persisted.getId(), response.id());
        assertEquals("Ada", response.displayName());
        assertEquals(email, response.email());
        assertEquals(Role.USER, response.role());
        // PostgreSQL stores microsecond precision. The response is mapped before a database reload.
        assertNotNull(response.createdAt());
        assertTrue(java.time.Duration.between(response.createdAt(), persisted.getCreatedAt()).abs().toNanos() <= 1_000);
        var json = JsonMapper.builder().build().valueToTree(response);
        assertEquals(5, json.size());
        assertFalse(json.has("password"));
        assertFalse(json.has("passwordHash"));
        assertFalse(json.toString().contains(hash));
    }

    @Test
    void sequentialNormalizedDuplicateLeavesOneUser() {
        String email = newEmail();
        authService.register(request(email, PASSWORD));
        var duplicate = assertThrows(DuplicateResourceException.class,
                () -> authService.register(request(" " + email.toUpperCase(Locale.ROOT) + " ", PASSWORD)));
        assertEquals(DUPLICATE_MESSAGE, duplicate.getMessage());
        assertEquals(1L, countUsers(email));
    }

    @Test
    void invalidDirectInputCreatesNoUser() {
        String email = newEmail();
        assertThrows(InvalidRequestException.class, () -> authService.register(request(email, "too short")));
        assertFalse(users.existsByEmail(email));
    }

    @Test
    void registrationRejectsAmbientTransaction() {
        String email = newEmail();
        assertThrows(IllegalTransactionStateException.class, () ->
                transactions.executeWithoutResult(status -> authService.register(request(email, PASSWORD))));
        assertFalse(users.existsByEmail(email));
    }

    @Test
    void concurrentNormalizedDuplicateIsRejectedByDatabaseConstraint() throws Exception {
        String email = newEmail();
        String racePassword = "  unique race " + UUID.randomUUID() + "  ";
        var bothPassedPrecheck = new CyclicBarrier(2);
        var encoded = new AtomicInteger();
        doAnswer(invocation -> {
            bothPassedPrecheck.await(10, TimeUnit.SECONDS);
            String hash = (String) invocation.callRealMethod();
            encoded.incrementAndGet();
            return hash;
        }).when(encoder).encode(racePassword);

        var workers = Executors.newFixedThreadPool(2);
        try {
            var first = workers.submit(() -> authService.register(request(email, racePassword)));
            var second = workers.submit(() ->
                    authService.register(request(" " + email.toUpperCase(Locale.ROOT) + " ", racePassword)));
            int successes = 0;
            int duplicates = 0;
            UUID winner = null;
            for (var attempt : List.of(first, second)) {
                try {
                    UserResponse response = attempt.get(20, TimeUnit.SECONDS);
                    assertEquals(email, response.email());
                    winner = response.id();
                    successes++;
                } catch (ExecutionException failure) {
                    var duplicate = assertInstanceOf(DuplicateResourceException.class, failure.getCause());
                    assertEquals(DUPLICATE_MESSAGE, duplicate.getMessage());
                    assertNull(duplicate.getCause());
                    duplicates++;
                }
            }
            assertEquals(2, encoded.get());
            assertEquals(1, successes);
            assertEquals(1, duplicates);
            assertEquals(1L, countUsers(email));
            assertEquals(winner, users.findByEmail(email).orElseThrow().getId());
        } finally {
            workers.shutdownNow();
            assertTrue(workers.awaitTermination(10, TimeUnit.SECONDS), "Registration workers did not terminate");
        }
    }

    private String newEmail() {
        return UUID.randomUUID() + "@example.com";
    }

    private RegisterRequest request(String email, String password) {
        return new RegisterRequest(" Ada ", email, password);
    }

    private long countUsers(String email) {
        return db.queryForObject("select count(*) from users where email = ?", Long.class, email);
    }
}
