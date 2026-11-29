package com.codecommitai.repository.service;

import com.codecommitai.auth.dto.UserResponse;
import com.codecommitai.auth.enums.Role;
import com.codecommitai.auth.security.BearerAccount;
import com.codecommitai.exception.DuplicateResourceException;
import com.codecommitai.exception.ResourceNotFoundException;
import com.codecommitai.repository.dto.CreateRepositoryRequest;
import com.codecommitai.repository.dto.RepositoryResponse;
import com.codecommitai.repository.repository.RepositoryRepository;
import com.codecommitai.support.PostgresIntegrationTest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.authentication.AuthenticationCredentialsNotFoundException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.json.JsonMapper;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.*;

class RepositoryIsolationIntegrationTest extends PostgresIntegrationTest {

    @Autowired private RepositoryService service;
    @Autowired private RepositoryRepository repositories;

    @AfterEach
    void clearIdentity() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void isolatesBothOwnersAndConcealsUnassignedAndMissingRepositories() {
        UUID a = newAccount();
        UUID b = newAccount();
        UUID legacy = newRepository();
        UUID file = seedSearchFile(legacy, "Legacy.java");
        db.update("insert into indexing_jobs(repository_id,status) values (?,'COMPLETED')", legacy);
        var snapshot = downstream(legacy, file);
        assertNotNull(snapshot);
        var input = request();
        // MVC ignores unknown fields. Ownership must always come from the authenticated account.
        var mapper = JsonMapper.builder().disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES).build();
        var json = mapper.valueToTree(input);
        var withSpoofedOwner = mapper.readValue(json.toString().replaceFirst("\\{",
                "{\"ownerUserId\":\"" + b + "\","), CreateRepositoryRequest.class);
        var ownedByA = as(a, () -> service.create(withSpoofedOwner));
        var ownedByB = as(b, () -> service.create(request()));

        assertEquals(a, repositories.findById(ownedByA.id()).orElseThrow().getOwnerUserId());
        assertEquals(b, repositories.findById(ownedByB.id()).orElseThrow().getOwnerUserId());
        assertEquals(input.owner(), ownedByA.owner());
        assertEquals(input.description(), ownedByA.description());
        assertEquals(input.htmlUrl(), ownedByA.htmlUrl());
        assertEquals(input.defaultBranch(), ownedByA.defaultBranch());
        assertTenant(a, ownedByA.id(), ownedByB.id(), legacy);
        assertTenant(b, ownedByB.id(), ownedByA.id(), legacy);
        assertNull(repositories.findById(legacy).orElseThrow().getOwnerUserId());
        assertEquals(snapshot, downstream(legacy, file));
    }

    @Test
    void unauthenticatedCreationDoesNotPersistAnything() {
        SecurityContextHolder.clearContext();
        var input = request();
        assertThrows(AuthenticationCredentialsNotFoundException.class, () -> service.create(input));
        assertTrue(repositories.findByGithubId(input.githubId()).isEmpty());
    }

    @Test
    void foreignAndLegacyDuplicatesDoNotReturnOrClaimExistingRepositories() {
        UUID a = newAccount(), b = newAccount();
        var input = request();
        var owned = as(a, () -> service.create(input));
        assertDuplicate(b, input);
        var legacy = repositories.findById(newRepository()).orElseThrow();
        var request = new CreateRepositoryRequest(legacy.getGithubId(), legacy.getOwner(), legacy.getName(),
                legacy.getFullName(), "main", "", "", false);
        assertDuplicate(a, request);
        assertDuplicate(b, request);
        assertNull(repositories.findById(legacy.getId()).orElseThrow().getOwnerUserId());
        assertEquals(a, repositories.findById(owned.id()).orElseThrow().getOwnerUserId());

        var invalid = new CreateRepositoryRequest(null, "namespace", "invalid", "namespace/invalid",
                "main", "", "", false);
        assertThrows(DataIntegrityViolationException.class, () -> as(b, () -> service.create(invalid)));
    }

    @Test
    void concurrentCrossUserCreationYieldsOneOwnerAndOneSanitizedConflict() throws Exception {
        UUID a = newAccount(), b = newAccount();
        var input = request();
        var start = new CyclicBarrier(2);
        var workers = Executors.newFixedThreadPool(2);
        try {
            var attempts = List.of(workers.submit(() -> {
                start.await(10, TimeUnit.SECONDS);
                return as(a, () -> service.create(input));
            }), workers.submit(() -> {
                start.await(10, TimeUnit.SECONDS);
                return as(b, () -> service.create(input));
            }));
            int successes = 0, conflicts = 0;
            for (var attempt : attempts) {
                try {
                    assertNotNull(attempt.get(20, TimeUnit.SECONDS).id());
                    successes++;
                } catch (ExecutionException failed) {
                    assertSanitized(assertInstanceOf(DuplicateResourceException.class, failed.getCause()));
                    conflicts++;
                }
            }
            assertEquals(1, successes);
            assertEquals(1, conflicts);
            var winner = repositories.findByGithubId(input.githubId()).orElseThrow();
            assertTrue(List.of(a, b).contains(winner.getOwnerUserId()));
            assertEquals(1L, db.queryForObject("select count(*) from repositories where github_id = ?",
                    Long.class, input.githubId()));
            UUID loser = a.equals(winner.getOwnerUserId()) ? b : a;
            assertTrue(as(loser, service::findAll).isEmpty());
            assertThrows(ResourceNotFoundException.class, () -> as(loser, () -> service.findById(winner.getId())));
        } finally {
            workers.shutdownNow();
            assertTrue(workers.awaitTermination(10, TimeUnit.SECONDS), "Creation workers did not terminate");
        }
    }

    private void assertTenant(UUID owner, UUID owned, UUID foreign, UUID legacy) {
        as(owner, () -> {
            assertEquals(List.of(owned), service.findAll().stream().map(RepositoryResponse::id).toList());
            assertEquals(owned, service.findById(owned).id());
            for (UUID id : List.of(foreign, legacy, UUID.randomUUID())) {
                assertEquals("Repository not found",
                        assertThrows(ResourceNotFoundException.class, () -> service.findById(id)).getMessage());
            }
            return null;
        });
    }

    private void assertDuplicate(UUID owner, CreateRepositoryRequest request) {
        assertSanitized(assertThrows(DuplicateResourceException.class, () -> as(owner, () -> service.create(request))));
    }

    private void assertSanitized(DuplicateResourceException conflict) {
        assertEquals("Repository already exists", conflict.getMessage());
        assertNull(conflict.getCause());
    }

    private String downstream(UUID repositoryId, UUID file) {
        return db.queryForObject("""
                select jsonb_build_array(to_jsonb(f),to_jsonb(c),to_jsonb(e),to_jsonb(j))::text
                from repository_files f join code_chunks c on c.repository_file_id=f.id
                join embeddings e on e.code_chunk_id=c.id
                join indexing_jobs j on j.repository_id=f.repository_id
                where f.id=? and f.repository_id=?
                """, String.class, file, repositoryId);
    }

    private UUID newAccount() {
        return db.queryForObject("""
                insert into users(email,password_hash,display_name)
                values (?, 'synthetic-fixture-hash', 'Fixture') returning id
                """, UUID.class, UUID.randomUUID() + "@example.com");
    }

    private CreateRepositoryRequest request() {
        UUID id = UUID.randomUUID();
        return new CreateRepositoryRequest(id.getLeastSignificantBits(), "namespace", id.toString(),
                "namespace/" + id, "main", "fixture metadata", "https://example.invalid/project", false);
    }

    private <T> T as(UUID owner, Supplier<T> action) {
        var context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(
                new BearerAccount(new UserResponse(owner, "Fixture", "fixture@example.com", Role.USER, Instant.EPOCH)),
                null, List.of()));
        SecurityContextHolder.setContext(context);
        try {
            return action.get();
        } finally {
            SecurityContextHolder.clearContext();
        }
    }
}
