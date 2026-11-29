package com.codecommitai.support;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import java.util.Arrays;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class PopulatedV3MigrationTest {
    @Test void v4PreservesPopulatedV3RowsAndMarksThemAsLegacy() {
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
    }

    private List<String> legacyRows(JdbcTemplate db) {
        // Compare all existing columns, including generated IDs, timestamps, source, syntax metadata and vectors.
        return db.queryForList("""
                select jsonb_build_array(to_jsonb(r)-'writer_epoch',
                    to_jsonb(f)-'chunker_version'-'chunking_outcome', to_jsonb(c), to_jsonb(e), to_jsonb(j))::text
                from repositories r join repository_files f on f.repository_id=r.id
                join code_chunks c on c.repository_file_id=f.id join embeddings e on e.code_chunk_id=c.id
                join indexing_jobs j on j.repository_id=r.id order by f.path
                """, String.class);
    }
}
