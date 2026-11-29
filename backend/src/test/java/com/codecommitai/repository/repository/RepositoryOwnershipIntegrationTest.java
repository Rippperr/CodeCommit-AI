package com.codecommitai.repository.repository;

import com.codecommitai.repository.entity.Repository;
import com.codecommitai.support.PostgresIntegrationTest;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.postgresql.util.PSQLException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class RepositoryOwnershipIntegrationTest extends PostgresIntegrationTest {

    @Autowired private RepositoryRepository repositories;
    @Autowired private Flyway flyway;

    @Test
    void freshSchemaAppliesThroughV6AndSupportsOwnerScopedQueries() {
        assertEquals("6", flyway.info().current().getVersion().getVersion());
        flyway.validate();
        UUID owner = newAccount();
        UUID other = newAccount();
        var owned = repositories.saveAndFlush(repository(owner));
        var foreign = repositories.saveAndFlush(repository(other));
        var legacy = repositories.saveAndFlush(repository(null));

        var loaded = repositories.findByIdAndOwnerUserId(owned.getId(), owner).orElseThrow();
        assertEquals(owner, loaded.getOwnerUserId());
        assertEquals("github-namespace", loaded.getOwner());
        assertTrue(repositories.existsByIdAndOwnerUserId(owned.getId(), owner));
        assertTrue(repositories.findByIdAndOwnerUserId(owned.getId(), other).isEmpty());
        assertFalse(repositories.existsByIdAndOwnerUserId(owned.getId(), other));
        assertEquals(java.util.List.of(owned.getId()),
                repositories.findAllByOwnerUserId(owner).stream().map(Repository::getId).toList());
        assertEquals(java.util.List.of(foreign.getId()),
                repositories.findAllByOwnerUserId(other).stream().map(Repository::getId).toList());
        assertEquals(owned.getId(), repositories.findByGithubIdAndOwnerUserId(owned.getGithubId(), owner)
                .orElseThrow().getId());
        assertEquals(owned.getId(), repositories.findByFullNameAndOwnerUserId(owned.getFullName(), owner)
                .orElseThrow().getId());
        assertTrue(repositories.findByGithubIdAndOwnerUserId(owned.getGithubId(), other).isEmpty());
        assertTrue(repositories.findByFullNameAndOwnerUserId(owned.getFullName(), other).isEmpty());
        assertTrue(repositories.findByIdAndOwnerUserId(legacy.getId(), owner).isEmpty());
        assertNull(repositories.findById(legacy.getId()).orElseThrow().getOwnerUserId());

        assertTrue(repositories.findAllByOwnerUserId(null).isEmpty());
        assertTrue(repositories.findByIdAndOwnerUserId(legacy.getId(), null).isEmpty());
        assertFalse(repositories.existsByIdAndOwnerUserId(legacy.getId(), null));
        assertTrue(repositories.findByGithubIdAndOwnerUserId(legacy.getGithubId(), null).isEmpty());
        assertTrue(repositories.findByFullNameAndOwnerUserId(legacy.getFullName(), null).isEmpty());
    }

    @Test
    void protectsOwnedRepositoriesAndRejectsNonexistentAccounts() {
        UUID owner = newAccount();
        var owned = repositories.saveAndFlush(repository(owner));
        assertConstraint("23503", "fk_repositories_owner_user",
                () -> repositories.saveAndFlush(repository(UUID.randomUUID())));
        assertConstraint("23001", "fk_repositories_owner_user",
                () -> db.update("delete from users where id = ?", owner));
        assertTrue(repositories.existsByIdAndOwnerUserId(owned.getId(), owner));
        assertEquals(1L, db.queryForObject("select count(*) from users where id = ?", Long.class, owner));
    }

    @Test
    void githubIdentityRemainsGloballyUniqueAcrossOwners() {
        UUID other = newAccount();
        var owned = repositories.saveAndFlush(repository(newAccount()));
        var sameGithubId = repository(other);
        sameGithubId.setGithubId(owned.getGithubId());
        assertConstraint("23505", "repositories_github_id_key", () -> repositories.saveAndFlush(sameGithubId));
        var sameName = repository(other);
        sameName.setFullName(owned.getFullName());
        assertConstraint("23505", "repositories_full_name_key", () -> repositories.saveAndFlush(sameName));
    }

    private UUID newAccount() {
        return db.queryForObject("""
                insert into users(email, password_hash, display_name)
                values (?, 'synthetic-fixture-hash', 'Fixture') returning id
                """, UUID.class, UUID.randomUUID() + "@example.com");
    }

    private Repository repository(UUID owner) {
        UUID id = UUID.randomUUID();
        var repository = owner == null ? new Repository() : new Repository(owner);
        repository.setGithubId(id.getLeastSignificantBits());
        repository.setOwner("github-namespace");
        repository.setName(id.toString());
        repository.setFullName("github-namespace/" + id);
        return repository;
    }

    private void assertConstraint(String state, String name, org.junit.jupiter.api.function.Executable operation) {
        var failure = assertThrows(DataIntegrityViolationException.class, operation);
        var pg = assertInstanceOf(PSQLException.class, failure.getMostSpecificCause());
        assertEquals(state, pg.getSQLState());
        assertEquals(name, pg.getServerErrorMessage().getConstraint());
    }
}
