package com.codecommitai.support;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.postgresql.util.PSQLException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import java.util.Arrays;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class PopulatedV3MigrationTest {
    @Test void v4ThroughV6PreservePopulatedRowsAndExpectedMetadata() {
        var cluster = DisposablePostgres.INSTANCE;
        // Dedicated database in the fixture-owned cluster, independent of Spring's migrated database.
        String name = "migration_" + UUID.randomUUID().toString().replace("-", "");
        var admin = new JdbcTemplate(new DriverManagerDataSource(cluster.url, "fixture", cluster.password));
        admin.execute("create database " + name);
        String url = cluster.url.substring(0, cluster.url.lastIndexOf('/') + 1) + name;
        var dataSource = new DriverManagerDataSource(url, "fixture", cluster.password);
        var db = new JdbcTemplate(dataSource);
        db.execute("create extension vector");
        var v3 = Flyway.configure().dataSource(dataSource).target("3").load();
        v3.migrate();
        assertEquals("3", v3.info().current().getVersion().getVersion());

        UUID repo = UUID.randomUUID();
        db.update("insert into repositories(id,github_id,owner,name,full_name) values (?,1,'fixture','demo','fixture/demo')", repo);
        for (String path : List.of("A.java", "README.md")) {
            UUID file = UUID.randomUUID(), chunk = UUID.randomUUID();
            String text = path.equals("A.java") ? "class A {}" : "# demo";
            db.update("insert into repository_files(id,repository_id,path,file_name,content,github_sha) " +
                    "values (?,?,?,?,?,encode(digest(convert_to('blob ' || octet_length(?::text), 'UTF8') " +
                    "|| decode('00','hex') || convert_to(?,'UTF8'),'sha1'),'hex'))", file, repo, path, path, text, text, text);
            db.update("insert into code_chunks(id,repository_file_id,chunk_index,start_line,end_line,content) " +
                    "values (?,?,0,1,1,?)", chunk, file, text);
            float[] vector = new float[1536];
            vector[0] = text.length();
            db.update("insert into embeddings(code_chunk_id,embedding,model,dimensions) values (?,?::vector,'fixture',1536)",
                    chunk, Arrays.toString(vector));
        }
        db.update("insert into indexing_jobs(repository_id,status,total_files,processed_files) values (?,'COMPLETED',2,2)", repo);
        var before = legacyRows(db);
        assertEquals(2, before.size());
        var v4 = Flyway.configure().dataSource(dataSource).target("4").load();
        assertEquals(1, v4.migrate().migrationsExecuted);
        assertEquals("4", v4.info().current().getVersion().getVersion());
        assertEquals(before, legacyRows(db));
        assertEquals(0L, db.queryForObject("select writer_epoch from repositories where id=?", Long.class, repo));
        assertEquals(2, db.queryForObject("select count(*) from repository_files where repository_id=? " +
                "and chunker_version=0 and chunking_outcome is null", Integer.class, repo));
        v4.validate();

        var v4Metadata = publicationMetadata(db);
        var v5 = Flyway.configure().dataSource(dataSource).target("5").load();
        assertEquals(1, v5.migrate().migrationsExecuted);
        assertEquals("5", v5.info().current().getVersion().getVersion());
        assertEquals(before, legacyRows(db));
        assertEquals(v4Metadata, publicationMetadata(db));
        assertEquals(0L, db.queryForObject("select count(*) from users", Long.class));
        verifyUserDefaultsAndConstraints(db);
        v5.validate();

        db.update("update repositories set writer_epoch = 7 where id = ?", repo);
        db.update("update repository_files set chunker_version = 1, chunking_outcome = 'FIXED' where repository_id = ?", repo);
        var beforeV6Metadata = publicationMetadata(db);
        String beforeV6User = db.queryForObject("select to_jsonb(u)::text from users u", String.class);
        var v6 = Flyway.configure().dataSource(dataSource).target("6").load();
        assertEquals(1, v6.migrate().migrationsExecuted);
        assertEquals("6", v6.info().current().getVersion().getVersion());
        assertEquals(before, legacyRows(db));
        assertEquals(beforeV6Metadata, publicationMetadata(db));
        assertEquals(beforeV6User, db.queryForObject("select to_jsonb(u)::text from users u", String.class));
        assertEquals(1L, db.queryForObject(
                "select count(*) from repositories where id = ? and owner_user_id is null", Long.class, repo));
        assertEquals("r", db.queryForObject("""
                select confdeltype::text from pg_constraint
                where conrelid = 'repositories'::regclass and confrelid = 'users'::regclass
                    and conname = 'fk_repositories_owner_user' and contype = 'f'
                """, String.class));
        String ownershipIndex = db.queryForObject("""
                select indexdef from pg_indexes where schemaname = 'public' and tablename = 'repositories'
                    and indexname = 'idx_repositories_owner_user_id'
                """, String.class);
        assertTrue(ownershipIndex.contains("(owner_user_id) WHERE (owner_user_id IS NOT NULL)"));
        assertEquals(2L, db.queryForObject("""
                select count(*) from pg_constraint where conrelid = 'repositories'::regclass
                    and contype = 'u' and conname in ('repositories_github_id_key', 'repositories_full_name_key')
                """, Long.class));
        v6.validate();
    }

    private List<String> publicationMetadata(JdbcTemplate db) {
        return db.queryForList("""
                select jsonb_build_array(r.writer_epoch, f.chunker_version, f.chunking_outcome)::text
                from repositories r join repository_files f on f.repository_id = r.id order by f.path
                """, String.class);
    }

    private void verifyUserDefaultsAndConstraints(JdbcTemplate db) {
        db.queryForObject("""
                insert into users(email, password_hash, display_name)
                values ('fixture@example.com', 'synthetic-test-hash', 'Fixture')
                returning id, role, enabled, created_at, updated_at
                """, (row, index) -> {
            assertNotNull(row.getObject("id", UUID.class));
            assertEquals("USER", row.getString("role"));
            assertTrue(row.getBoolean("enabled"));
            var created = row.getObject("created_at", OffsetDateTime.class);
            assertNotNull(created);
            assertEquals(created, row.getObject("updated_at", OffsetDateTime.class));
            return row.getObject("id", UUID.class);
        });

        // DriverManagerDataSource opens an autocommit connection for each statement.
        assertUserConstraint(db, "23505", "uq_users_email",
                "fixture@example.com", "synthetic-test-hash", "Fixture", "USER");
        for (String email : List.of("", " Fixture@example.com ", "UPPER@example.com")) {
            assertUserConstraint(db, "23514", "chk_users_email_normalized",
                    email, "synthetic-test-hash", "Fixture", "USER");
        }
        assertUserConstraint(db, "23514", "chk_users_display_name", "name@example.com",
                "synthetic-test-hash", " \t", "USER");
        assertUserConstraint(db, "23514", "chk_users_password_hash", "hash@example.com",
                " \t", "Fixture", "USER");
        assertUserConstraint(db, "23514", "chk_users_role", "role@example.com",
                "synthetic-test-hash", "Fixture", "ADMIN");
        assertEquals(1L, db.queryForObject("select count(*) from users", Long.class));
    }

    private void assertUserConstraint(JdbcTemplate db, String sqlState, String constraint,
                                      String email, String hash, String displayName, String role) {
        var failure = assertThrows(DataIntegrityViolationException.class, () -> db.update("""
                insert into users(email, password_hash, display_name, role) values (?, ?, ?, ?)
                """, email, hash, displayName, role));
        var pgFailure = assertInstanceOf(PSQLException.class, failure.getMostSpecificCause());
        assertEquals(sqlState, pgFailure.getSQLState());
        assertNotNull(pgFailure.getServerErrorMessage());
        assertEquals(constraint, pgFailure.getServerErrorMessage().getConstraint());
    }

    private List<String> legacyRows(JdbcTemplate db) {
        // Compare all existing columns, including generated IDs, timestamps, source, syntax metadata and vectors.
        return db.queryForList("""
                select jsonb_build_array(to_jsonb(r)-'writer_epoch'-'owner_user_id',
                    to_jsonb(f)-'chunker_version'-'chunking_outcome', to_jsonb(c), to_jsonb(e), to_jsonb(j))::text
                from repositories r join repository_files f on f.repository_id=r.id
                join code_chunks c on c.repository_file_id=f.id join embeddings e on e.code_chunk_id=c.id
                join indexing_jobs j on j.repository_id=r.id order by f.path
                """, String.class);
    }
}
