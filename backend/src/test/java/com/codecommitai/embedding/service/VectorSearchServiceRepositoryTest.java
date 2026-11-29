package com.codecommitai.embedding.service;

import com.codecommitai.embedding.dto.VectorSearchResult;
import com.codecommitai.codechunk.service.FilePublication;
import com.codecommitai.embedding.entity.Embedding;
import com.codecommitai.indexing.service.RepositoryWriter;
import com.codecommitai.repositoryfile.repository.RepositoryFileRepository;
import jakarta.persistence.EntityManager;
import org.hibernate.Session;
import org.hibernate.SessionEventListener;
import org.springframework.transaction.support.TransactionTemplate;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import com.codecommitai.support.PostgresIntegrationTest;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.List;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

import static org.mockito.Mockito.when;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class VectorSearchServiceRepositoryTest extends PostgresIntegrationTest {

    private UUID repositoryId;

    @org.junit.jupiter.api.BeforeEach
    void seed() {
        repositoryId = newRepository();
        seedSearchFile(repositoryId, "Included.java");
        seedSearchFile(newRepository(), "Foreign.java");
    }

    @Autowired
    private VectorSearchService vectorSearchService;

    @Autowired private FilePublication publication;
    @Autowired private RepositoryWriter writer;
    @Autowired private RepositoryFileRepository files;
    @Autowired private TransactionTemplate transactions;
    @Autowired private EntityManager em;

    @Test
    void searchByRepository_shouldReturnResultsFromSelectedRepository() {

        String query = "repository service";

        float[] queryVector =
                embeddings.generateEmbedding(query);

        List<VectorSearchResult> results =
                vectorSearchService.searchByRepository(
                        repositoryId,
                        queryVector,
                        10
                );

        assertFalse(
                results.isEmpty(),
                "Semantic search should return results"
        );

        assertTrue(
                results.size() <= 10,
                "Result count must not exceed the requested limit"
        );

        for (VectorSearchResult result : results) {

            assertEquals("Included.java", result.filePath());
            assertNotNull(result.fileName());
            assertNotNull(result.chunkIndex());
            assertNotNull(result.startLine());
            assertNotNull(result.endLine());
            assertNotNull(result.content());
            assertNotNull(result.cosineDistance());
        }
    }

    @Test
    void searchByRepository_shouldRespectLimit() {

        String query = "repository";

        float[] queryVector =
                embeddings.generateEmbedding(query);

        List<VectorSearchResult> results =
                vectorSearchService.searchByRepository(
                        repositoryId,
                        queryVector,
                        5
                );

        assertTrue(
                results.size() <= 5,
                "Semantic search must respect the requested limit"
        );
    }

    @Test
    void filtersBeforeLimitingBothGlobalAndRepositorySearches() {
        String model = "active-" + repositoryId;
        when(embeddings.getModelName()).thenReturn(model);
        UUID included = seedSearchFile(repositoryId, "Z-compatible");
        UUID wrongDimensions = seedSearchFile(repositoryId, "A-wrong-dimensions");
        UUID foreign = seedSearchFile(newRepository(), "B-foreign");
        for (UUID file : List.of(included, wrongDimensions, foreign)) {
            db.update("""
                    update embeddings e set model=?, dimensions=? from code_chunks c
                    where c.id=e.code_chunk_id and c.repository_file_id=?
                    """, model, file.equals(wrongDimensions) ? 768 : 1536, file);
        }
        // All seeded vectors are identical. Without the predicates the earlier paths would win.
        float[] vector = embeddings.generateEmbedding("query");
        assertEquals(List.of("Z-compatible"), vectorSearchService.searchByRepository(repositoryId, vector, 1)
                .stream().map(VectorSearchResult::filePath).toList());
        assertEquals(List.of("B-foreign", "Z-compatible"), vectorSearchService.search(vector, 10)
                .stream().map(VectorSearchResult::filePath).toList());
    }

    @Test
    void dimensionsAgreeWithMigratedColumnAndIncompatibleQueriesFailBeforeComparison() {
        assertEquals("vector(" + Embedding.STORAGE_DIMENSIONS + ")", db.queryForObject("""
                select format_type(atttypid, atttypmod) from pg_attribute
                where attrelid = 'embeddings'::regclass and attname = 'embedding'
                """, String.class));
        assertThrows(IllegalArgumentException.class,
                () -> vectorSearchService.searchByRepository(repositoryId, new float[768], 1));
        when(embeddings.getDimensions()).thenReturn(768);
        assertThrows(IllegalStateException.class, () -> vectorSearchService.search(new float[768], 1));
    }

    @Test
    void readerFinishesFromOneSnapshotWhenPublicationCommitsAfterItsFirstSelect() throws Exception {
        var file = files.findByRepositoryIdAndPath(repositoryId, "Included.java").orElseThrow();
        float[] query = embeddings.generateEmbedding(file.getContent());
        var before = vectorSearchService.searchByRepository(repositoryId, query, 10);
        assertEquals(1, before.size());
        assertEquals(0.0, before.getFirst().cosineDistance(), 1e-6);

        String replacement = "class Included {\n    void replacement() {}\n}";
        byte[] bytes = replacement.getBytes(StandardCharsets.UTF_8);
        var sha = MessageDigest.getInstance("SHA-1");
        sha.update(("blob " + bytes.length + "\0").getBytes(StandardCharsets.US_ASCII));
        var prepared = publication.prepare(file, replacement, HexFormat.of().formatHex(sha.digest(bytes)));
        var ticket = writer.begin(repositoryId);
        var selected = new CountDownLatch(1);
        var committed = new CountDownLatch(1);
        var statements = new AtomicInteger();
        var executor = Executors.newSingleThreadExecutor();
        try {
            var reader = executor.submit(() -> transactions.execute(status -> {
                em.unwrap(Session.class).addEventListeners(new SessionEventListener() {
                    @Override public void jdbcExecuteStatementEnd() {
                        if (statements.incrementAndGet() == 1) {
                            selected.countDown();
                            try {
                                assertTrue(committed.await(15, TimeUnit.SECONDS), "publication did not commit");
                            } catch (InterruptedException e) {
                                Thread.currentThread().interrupt();
                                throw new AssertionError(e);
                            }
                        }
                    }
                });
                return vectorSearchService.searchByRepository(repositoryId, query, 10);
            }));
            assertTrue(selected.await(15, TimeUnit.SECONDS), "reader did not execute its select");
            int published = publication.publish(ticket, prepared);
            committed.countDown();
            assertEquals(before, reader.get(15, TimeUnit.SECONDS));
            assertEquals(1, statements.get(), "content, metadata and distance must come from the same SELECT");

            var after = vectorSearchService.searchByRepository(repositoryId, query, 10);
            assertEquals(published, after.size());
            assertTrue(after.size() > 1);
            for (var row : after) {
                var chunk = prepared.plan().chunks().get(row.chunkIndex());
                assertEquals(chunk.getContent(), row.content());
                assertEquals(chunk.getStartLine(), row.startLine());
                assertEquals(chunk.getEndLine(), row.endLine());
                assertNotNull(row.cosineDistance());
            }
        } finally {
            committed.countDown();
            executor.shutdownNow();
            assertTrue(executor.awaitTermination(15, TimeUnit.SECONDS));
        }
    }

    @Test
    void searchByRepository_shouldRejectNullRepositoryId() {

        float[] queryVector =
                embeddings.generateEmbedding("repository");

        IllegalArgumentException exception =
                assertThrows(
                        IllegalArgumentException.class,
                        () -> vectorSearchService.searchByRepository(
                                null,
                                queryVector,
                                10
                        )
                );

        assertEquals(
                "Repository ID cannot be null",
                exception.getMessage()
        );
    }
}
