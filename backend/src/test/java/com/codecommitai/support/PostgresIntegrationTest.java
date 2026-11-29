package com.codecommitai.support;

import com.codecommitai.ai.provider.TextGenerationProvider;
import com.codecommitai.embedding.provider.EmbeddingProvider;
import com.codecommitai.github.service.GitHubService;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.util.Arrays;
import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.when;

// Cached Spring contexts share one small PostgreSQL cluster. Keep capacity for JDBC migration checks.
@SpringBootTest(properties = {"spring.jpa.hibernate.ddl-auto=validate", "spring.flyway.enabled=true",
        "spring.jpa.open-in-view=false", "spring.datasource.hikari.maximum-pool-size=4",
        "spring.datasource.hikari.minimum-idle=0", "github.api.base-url=http://127.0.0.1:1", "github.api.token="})
public abstract class PostgresIntegrationTest {
    @Autowired protected JdbcTemplate db;
    @MockitoBean protected EmbeddingProvider embeddings;
    @MockitoBean protected TextGenerationProvider textProvider;
    @MockitoBean protected GitHubService github;

    @DynamicPropertySource
    static void isolatedDatabase(DynamicPropertyRegistry properties) {
        var cluster = DisposablePostgres.INSTANCE;
        properties.add("spring.datasource.url", () -> cluster.url);
        properties.add("spring.datasource.username", () -> "fixture");
        properties.add("spring.datasource.password", () -> cluster.password);
        properties.add("spring.flyway.url", () -> cluster.url);
        properties.add("spring.flyway.user", () -> "fixture");
        properties.add("spring.flyway.password", () -> cluster.password);
    }

    @BeforeEach
    void fakeProviders() {
        when(embeddings.getModelName()).thenReturn("fixture");
        when(embeddings.getDimensions()).thenReturn(1536);
        when(embeddings.generateEmbedding(anyString())).thenAnswer(i -> vector(i.getArgument(0)));
        when(embeddings.generateEmbeddings(anyList())).thenAnswer(i ->
                i.<List<String>>getArgument(0).stream().map(this::vector).toList());
        when(textProvider.generateText(anyString())).thenReturn("fixture answer");
    }

    private float[] vector(String text) {
        float[] vector = new float[1536];
        vector[Math.floorMod(text.hashCode(), vector.length)] = 1;
        return vector;
    }

    protected UUID newRepository() {
        UUID id = UUID.randomUUID();
        db.update("insert into repositories(id, github_id, owner, name, full_name) values (?, ?, 'test', ?, ?)",
                id, id.getLeastSignificantBits(), id.toString(), "test/" + id);
        return id;
    }

    protected UUID seedSearchFile(UUID repo, String path) {
        UUID file = UUID.randomUUID(), chunk = UUID.randomUUID();
        String content = "class Authentication { /* user authentication service */ }";
        db.update("insert into repository_files(id,repository_id,path,file_name,content) values (?,?,?,?,?)",
                file, repo, path, path, content);
        db.update("insert into code_chunks(id,repository_file_id,chunk_index,start_line,end_line,content) " +
                "values (?,?,0,1,1,?)", chunk, file, content);
        db.update("insert into embeddings(code_chunk_id,model,dimensions,embedding) values (?,'fixture',1536,?::vector)",
                chunk, Arrays.toString(vector(content)));
        return file;
    }
}
