package com.codecommitai.indexing;

import com.codecommitai.codechunk.service.FilePublication;
import com.codecommitai.codechunk.service.IndexMaintenance;
import com.codecommitai.embedding.service.EmbeddingService;
import com.codecommitai.github.dto.GitHubBlobResponse;
import com.codecommitai.github.dto.GitHubTreeResponse;
import com.codecommitai.indexing.service.IndexingService;
import com.codecommitai.indexing.service.RepositoryWriter;
import com.codecommitai.repositoryfile.repository.RepositoryFileRepository;
import com.codecommitai.support.PostgresIntegrationTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class AtomicIndexingTest extends PostgresIntegrationTest {
    @Autowired IndexingService indexing;
    @Autowired IndexMaintenance maintenance;
    @Autowired FilePublication publisher;
    @Autowired RepositoryWriter writer;
    @Autowired RepositoryFileRepository files;
    @Autowired EmbeddingService embeddingService;
    UUID repo;

    @BeforeEach void repository() { repo = newRepository(); }

    private String sha(String source) {
        byte[] bytes = source.getBytes(StandardCharsets.UTF_8);
        try {
            var hash = MessageDigest.getInstance("SHA-1");
            hash.update(("blob " + bytes.length + "\0").getBytes(StandardCharsets.US_ASCII));
            return HexFormat.of().formatHex(hash.digest(bytes));
        } catch (Exception e) { throw new AssertionError(e); }
    }

    private GitHubTreeResponse.TreeEntry entry(String path, String source) {
        var bytes = source.getBytes(StandardCharsets.UTF_8);
        String sha = sha(source);
        when(github.getBlob("test", repo.toString(), sha)).thenReturn(new GitHubBlobResponse(
                Base64.getEncoder().encodeToString(bytes), "base64", sha, (long) bytes.length));
        return new GitHubTreeResponse.TreeEntry(path, "100644", "blob", (long) bytes.length, sha, null);
    }

    private void tree(GitHubTreeResponse.TreeEntry... entries) {
        when(github.getRepositoryTree("test", repo.toString(), "main"))
                .thenReturn(new GitHubTreeResponse("tree", entries, false));
    }

    private UUID job() { return indexing.startIndexing(repo).getId(); }
    private void runIndex() { assertEquals("COMPLETED", indexing.executeIndexing(job()).getStatus()); }

    @Test void skipsSensitivePathsAndDecodedContentBeforeNewPublication() {
        var blockedPath = entry("nested/.env.local", "CONFIG=nonfunctional");
        var unsafe = entry("Unsafe.java", "class Unsafe { String password = \"fixture-only-secret\"; }");
        var safe = entry("Safe.java", "class Safe {}");
        tree(blockedPath, unsafe, safe);
        runIndex();
        assertEquals(List.of("Safe.java"), active().stream().map(row -> row.get("path")).distinct().toList());
        assertTrue(active().stream().allMatch(row -> row.get("embedding_id") != null));
        verify(github, never()).getBlob("test", repo.toString(), blockedPath.sha());
        verify(embeddings, atLeastOnce()).generateEmbeddings(argThat(batch -> batch.stream()
                .allMatch(text -> !text.contains("fixture-only-secret"))));
        verify(embeddings, never()).generateEmbeddings(argThat(batch -> batch.stream()
                .anyMatch(text -> text.contains("fixture-only-secret"))));
    }

    @Test void excludesUnchangedUnsafeCacheAndAtomicallyRemovesOldRevisionsAfterSuccessfulReindex() {
        String secret = "class Cached { String password = \"fixture-only-secret\"; }";
        var cached = legacyFile("Cached.java", secret);
        db.update("update repository_files set chunker_version=1 where id=?", cached);
        var switched = legacyFile("Changed.java", "class Changed {}");
        var unchanged = entry("Cached.java", secret);
        var changed = entry("Changed.java", "class Changed { String password = \"fixture-only-secret\"; }");
        var safe = entry("Safe.java", "class Safe {}");
        tree(unchanged, changed, safe);
        runIndex();
        assertEquals(0L, db.queryForObject("select count(*) from repository_files where id in (?,?)",
                Long.class, cached, switched));
        verify(github, never()).getBlob("test", repo.toString(), unchanged.sha());
        assertEquals(List.of("Safe.java"), active().stream().map(row -> row.get("path")).distinct().toList());
        assertEquals(1L, db.queryForObject("select writer_epoch from repositories where id=?", Long.class, repo));
    }

    @Test void providerFailureDoesNotApplyPlannedExclusionsOrDeleteValidSource() {
        String unsafe = "class Cached { String password = \"fixture-only-secret\"; }";
        legacyFile("Cached.java", unsafe);
        legacyFile("Valid.java", "class Valid {}");
        var previous = active();
        tree(entry("Cached.java", unsafe), entry("Valid.java", "class Valid { int i; }"));
        when(embeddings.generateEmbeddings(anyList())).thenThrow(new IllegalStateException("synthetic provider failure"));
        UUID failed = job();
        assertThrows(IllegalStateException.class, () -> indexing.executeIndexing(failed));
        assertEquals("Indexing failed", indexing.getJob(failed).getErrorMessage());
        assertEquals(previous, active());
    }

    private List<Map<String,Object>> active() {
        return db.queryForList("""
                select f.id,f.path,f.content,f.github_sha,f.chunker_version,f.chunking_outcome,
                       c.id as chunk_id,c.chunk_index,c.content as chunk_text,e.id as embedding_id,
                       e.model,e.embedding::text as vector
                from repository_files f left join code_chunks c on c.repository_file_id=f.id
                left join embeddings e on e.code_chunk_id=c.id
                where repository_id=? order by f.path,c.chunk_index
                """, repo);
    }

    @Test void failureAndRetryPreserveCompleteGenerations() {
        tree(entry("A.java", "class A {}"));
        runIndex();
        var old = active();
        tree(entry("A.java", "class A { int size() { return 2; } }"));
        doAnswer(i -> {
            assertFalse(TransactionSynchronizationManager.isActualTransactionActive());
            assertEquals(old, active());
            throw new IllegalStateException("provider credential=SYNTHETIC_SECRET");
        }).when(embeddings).generateEmbeddings(anyList());
        var failed = job();
        assertThrows(IllegalStateException.class, () -> indexing.executeIndexing(failed));
        assertEquals("FAILED", indexing.getJob(failed).getStatus());
        var failedJob = indexing.getJob(failed);
        assertEquals("Indexing failed", failedJob.getErrorMessage());
        failedJob.setErrorMessage("old provider token=SYNTHETIC_SECRET");
        assertEquals("Indexing failed", com.codecommitai.indexing.dto.IndexingJobResponse.from(failedJob).errorMessage());
        assertEquals(old, active());
        reset(embeddings);
        fakeEmbeddingSuccess();
        runIndex();
        var replacement = active();
        assertEquals(2, replacement.size());
        assertTrue(replacement.stream().allMatch(row -> row.get("embedding_id") != null &&
                sha("class A { int size() { return 2; } }").equals(row.get("github_sha"))));
        clearInvocations(embeddings);
        runIndex();
        assertEquals(replacement, active());
        verifyNoInteractions(embeddings);
    }

    private void fakeEmbeddingSuccess() {
        when(embeddings.getDimensions()).thenReturn(1536);
        when(embeddings.getModelName()).thenReturn("fixture");
        when(embeddings.generateEmbeddings(anyList())).thenAnswer(i -> i.<List<String>>getArgument(0).stream()
                .map(s -> { float[] v = new float[1536]; v[0] = 1; return v; }).toList());
    }

    @Test void retryAfterPartialJobPublishesOnlyUnfinishedFiles() {
        var first = entry("a.txt", "ready");
        var second = entry("b.txt", "pending");
        tree(first, second);
        when(embeddings.generateEmbeddings(List.of("pending"))).thenThrow(new IllegalStateException("fixture failure"));
        assertThrows(IllegalStateException.class, () -> indexing.executeIndexing(job()));
        var published = active();
        assertEquals(1, published.size());
        assertEquals("a.txt", published.getFirst().get("path"));
        reset(embeddings);
        fakeEmbeddingSuccess();
        runIndex();
        assertEquals(published.getFirst(), active().getFirst());
        verify(embeddings, never()).generateEmbeddings(List.of("ready"));
        verify(embeddings).generateEmbeddings(List.of("pending"));
    }

    @Test void emptyBlobIsAnIntentionalZeroChunkRevision() {
        tree(entry("A.txt", "old"));
        runIndex();
        tree(entry("A.txt", ""));
        clearInvocations(embeddings);
        runIndex();
        var row = active().getFirst();
        assertEquals("EMPTY", row.get("chunking_outcome"));
        assertEquals(sha(""), row.get("github_sha"));
        assertNull(row.get("chunk_id"));
        verify(embeddings, never()).generateEmbeddings(anyList());
    }

    @Test void persistenceFailureRollsBackSourceChunksVectorsAndRevision() {
        tree(entry("sample.txt", "previous generation"));
        runIndex();
        var before = active();
        // Force rejection at the final vector insert, after the old chunks were deleted
        // and the replacement source and chunks were flushed in the real transaction.
        db.execute("alter table embeddings add constraint fixture_reject_vector " +
                "check ((embedding::real[])[1] <> 42) not valid");
        try {
            float[] rejected = new float[1536];
            rejected[0] = 42;
            when(embeddings.generateEmbeddings(anyList())).thenReturn(List.of(rejected));
            tree(entry("sample.txt", "replacement generation"));
            assertThrows(DataIntegrityViolationException.class, () -> indexing.executeIndexing(job()));
            assertEquals(before, active());
        } finally {
            db.execute("alter table embeddings drop constraint fixture_reject_vector");
        }
    }

    @Test void missingDiscoveryOrBlobCannotDeleteOrRelabelExistingFiles() {
        tree(entry("A.java", "class A {}"), entry("B.txt", "keep"));
        runIndex();
        var before = active();
        for (var invalid : List.of(new GitHubTreeResponse("tree", null, false),
                new GitHubTreeResponse("tree", new GitHubTreeResponse.TreeEntry[0], true),
                new GitHubTreeResponse("tree", new GitHubTreeResponse.TreeEntry[0], null))) {
            when(github.getRepositoryTree("test", repo.toString(), "main")).thenReturn(invalid);
            assertThrows(IllegalStateException.class, () -> indexing.executeIndexing(job()));
            assertEquals(before, active());
        }
        var modified = entry("A.java", "class A { int changed; }");
        tree(modified);
        when(github.getBlob("test", repo.toString(), modified.sha())).thenReturn(null);
        assertThrows(IllegalStateException.class, () -> indexing.executeIndexing(job()));
        assertEquals(before, active());
        when(github.getBlob("test", repo.toString(), modified.sha())).thenReturn(new GitHubBlobResponse(
                Base64.getEncoder().encodeToString("wrong".getBytes(StandardCharsets.UTF_8)), "base64", modified.sha(), 5L));
        assertThrows(IllegalStateException.class, () -> indexing.executeIndexing(job()));
        assertEquals(before, active());
        tree();
        runIndex();
        assertTrue(active().isEmpty());
    }

    @Test void concurrentJobsAndMaintenanceFenceOlderWork() throws Exception {
        tree(entry("A.java", "class A {}"));
        var first = job();
        var preparing = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        when(embeddings.generateEmbeddings(anyList())).thenAnswer(i -> {
            if (i.<List<String>>getArgument(0).contains("class A {}")) {
                preparing.countDown();
                assertTrue(release.await(10, TimeUnit.SECONDS));
            }
            float[] vector = new float[1536]; vector[0] = 1;
            return List.of(vector);
        });
        var pool = Executors.newSingleThreadExecutor();
        try {
            var running = pool.submit(() -> indexing.executeIndexing(first));
            assertTrue(preparing.await(10, TimeUnit.SECONDS));
            assertThrows(IllegalStateException.class, () -> indexing.executeIndexing(first));
            assertEquals("RUNNING", indexing.getJob(first).getStatus());
            tree(entry("A.java", "class A { int winner; }"));
            runIndex();
            release.countDown();
            var failure = assertThrows(ExecutionException.class, () -> running.get(10, TimeUnit.SECONDS));
            assertInstanceOf(ConcurrentModificationException.class, failure.getCause());
            assertEquals("FAILED", indexing.getJob(first).getStatus());
            assertEquals("class A { int winner; }", active().getFirst().get("content"));
            assertThrows(IllegalStateException.class, () -> indexing.executeIndexing(first));
        } finally {
            release.countDown(); pool.shutdownNow();
        }
    }

    @Test void staleTicketOrChangedSourceRejectsPreparedReplacement() {
        tree(entry("A.txt", "one"));
        runIndex();
        var file = files.findAllByRepositoryId(repo).getFirst();
        var older = writer.begin(repo);
        var candidate = publisher.prepare(file, "two", sha("two"));
        maintenance.chunkFile(file.getId());
        var before = active();
        assertThrows(ConcurrentModificationException.class, () -> publisher.publish(older, candidate));
        assertEquals(before, active());
        var current = writer.begin(repo);
        db.update("update repository_files set content=? where id=?", "concurrent content", file.getId());
        assertThrows(ConcurrentModificationException.class, () -> publisher.publish(current, candidate));
        assertEquals(before.getFirst().get("embedding_id"), active().getFirst().get("embedding_id"));
    }

    private UUID legacyFile(String path, String source) {
        UUID file = seedSearchFile(repo, path);
        db.update("update repository_files set content=?,github_sha=? where id=?", source, sha(source), file);
        db.update("update code_chunks set content=? where repository_file_id=?", source, file);
        return file;
    }

    @Test void rerunningUpgradeJavaAfterSecondFileFailsResumesAtThatFile() {
        String first = "class A {}", second = "class B {}";
        legacyFile("A.java", first);
        legacyFile("B.java", second);
        var legacy = active();
        var failed = new IllegalStateException("second file embedding failed");
        doThrow(failed).when(embeddings).generateEmbeddings(List.of(second));
        assertSame(failed, assertThrows(IllegalStateException.class, () -> maintenance.upgradeJava(repo, false)));
        var partial = active();
        assertEquals(2, partial.size());
        assertEquals("JAVA_SYNTAX", partial.getFirst().get("chunking_outcome"));
        assertNotEquals(legacy.getFirst().get("embedding_id"), partial.getFirst().get("embedding_id"));
        assertEquals(legacy.getLast(), partial.getLast());

        reset(embeddings);
        fakeEmbeddingSuccess();
        var resumed = maintenance.upgradeJava(repo, false);
        assertEquals(List.of("B.java"), resumed.stream().map(IndexMaintenance.Preview::path).toList());
        verify(embeddings, never()).generateEmbeddings(List.of(first));
        verify(embeddings).generateEmbeddings(List.of(second));
        var completed = active();
        assertEquals(partial.getFirst(), completed.getFirst());
        assertEquals("JAVA_SYNTAX", completed.getLast().get("chunking_outcome"));
        assertEquals(sha(second), completed.getLast().get("github_sha"));
        assertNotNull(completed.getLast().get("embedding_id"));
        assertNotEquals(legacy.getLast().get("embedding_id"), completed.getLast().get("embedding_id"));
        clearInvocations(embeddings);
        assertTrue(maintenance.upgradeJava(repo, false).isEmpty());
        assertEquals(completed, active());
        verifyNoInteractions(embeddings, github);
    }

    enum MaintenanceOperation { REBUILD_REPOSITORY, REFRESH_CHUNK, REFRESH_REPOSITORY, UPGRADE_JAVA }

    private void maintain(MaintenanceOperation operation, UUID chunk) {
        switch (operation) {
            case REBUILD_REPOSITORY -> assertEquals(1, maintenance.chunkRepository(repo));
            case REFRESH_CHUNK -> assertEquals(chunk, embeddingService.generateForChunk(chunk).getCodeChunk().getId());
            case REFRESH_REPOSITORY -> assertEquals(1, embeddingService.generateForRepository(repo));
            case UPGRADE_JAVA -> assertEquals(1, maintenance.upgradeJava(repo, false).size());
        }
    }

    @ParameterizedTest @EnumSource(MaintenanceOperation.class)
    void maintenanceSupersedesInFlightIndexing(MaintenanceOperation operation) throws Exception {
        raceMaintenanceWithIndexing(operation, true);
    }

    @ParameterizedTest @EnumSource(MaintenanceOperation.class)
    void indexingSupersedesInFlightMaintenance(MaintenanceOperation operation) throws Exception {
        raceMaintenanceWithIndexing(operation, false);
    }

    private void raceMaintenanceWithIndexing(MaintenanceOperation operation, boolean indexingFirst) throws Exception {
        String original = "class A {}", updated = "class A { int updated; }";
        legacyFile("A.java", original);
        UUID chunk = (UUID) active().getFirst().get("chunk_id");
        tree(entry("A.java", updated));
        UUID jobId = job();
        var preparing = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        doAnswer(invocation -> {
            List<String> texts = invocation.getArgument(0);
            assertEquals(1, texts.size());
            if (texts.contains(indexingFirst ? updated : original)) {
                preparing.countDown();
                assertTrue(release.await(15, TimeUnit.SECONDS));
            }
            float[] vector = new float[1536];
            vector[0] = 1;
            return List.of(vector);
        }).when(embeddings).generateEmbeddings(anyList());
        Runnable index = () -> indexing.executeIndexing(jobId);
        Runnable maintenanceCall = () -> maintain(operation, chunk);
        var pool = Executors.newSingleThreadExecutor();
        try {
            var older = pool.submit(indexingFirst ? index : maintenanceCall);
            assertTrue(preparing.await(15, TimeUnit.SECONDS));
            (indexingFirst ? maintenanceCall : index).run();
            var winner = active();
            assertEquals(1, winner.size());
            assertEquals(indexingFirst ? original : updated, winner.getFirst().get("content"));
            assertNotNull(winner.getFirst().get("embedding_id"));
            release.countDown();
            var failure = assertThrows(ExecutionException.class, () -> older.get(15, TimeUnit.SECONDS));
            assertInstanceOf(ConcurrentModificationException.class, failure.getCause());
            assertEquals(winner, active());
            assertEquals(indexingFirst ? "FAILED" : "COMPLETED", indexing.getJob(jobId).getStatus());
        } finally {
            release.countDown();
            pool.shutdownNow();
            assertTrue(pool.awaitTermination(15, TimeUnit.SECONDS));
        }
    }

    @Test void unverifiableLegacySourceIsReportedAndRequiresFreshBlob() {
        var id = legacyFile("A.java", "class A {}");
        db.update("update repository_files set content='stale stored source' where id=?", id);
        var before = active();
        assertEquals("UNVERIFIED_SOURCE", maintenance.upgradeJava(repo, false).getFirst().outcome());
        assertEquals(before, active());
        verifyNoInteractions(embeddings);
        tree(entry("A.java", "class A {}"));
        runIndex();
        assertEquals("class A {}", active().getFirst().get("content"));
        assertTrue(maintenance.upgradeJava(repo, true).isEmpty());
    }

    @Test void standaloneEmbeddingMaintenancePreservesChunkIdsAndRejectsIncompatibleModels() {
        tree(entry("A.txt", "text"));
        runIndex();
        var before = active();
        UUID chunk = (UUID)before.getFirst().get("chunk_id");
        assertEquals(before.getFirst().get("embedding_id"), embeddingService.generateForChunk(chunk).getId());
        assertEquals(1, embeddingService.generateForRepository(repo));
        assertEquals(before, active());
        when(embeddings.getModelName()).thenReturn("different-model");
        assertThrows(IllegalStateException.class, () -> embeddingService.generateForChunk(chunk));
        assertEquals(before, active());
    }

    @Test void upgradeIsJavaOnlyResumableAndPreservesSha() {
        legacyFile("A.java", "record A(int x) { A { if(x<0) throw new Error(); } }");
        legacyFile("module-info.java", "module sample {}");
        legacyFile("README.md", "read me");
        var old = active();
        clearInvocations(embeddings, github);
        var preview = maintenance.upgradeJava(repo, true);
        assertEquals(List.of("JAVA_SYNTAX","JAVA_FALLBACK"), preview.stream().map(IndexMaintenance.Preview::outcome).toList());
        assertEquals(old, active());
        verifyNoInteractions(embeddings, github);
        var first = files.findByRepositoryIdAndPath(repo, "A.java").orElseThrow();
        maintenance.chunkFile(first.getId());
        assertEquals(List.of(preview.get(1)), maintenance.upgradeJava(repo, false));
        var after = active();
        assertEquals(old.stream().filter(r -> r.get("path").equals("README.md")).toList(),
                after.stream().filter(r -> r.get("path").equals("README.md")).toList());
        for (var row : after) {
            assertEquals(sha((String) row.get("content")), row.get("github_sha"));
            assertNotNull(row.get("embedding_id"));
        }
        clearInvocations(embeddings);
        assertTrue(maintenance.upgradeJava(repo, false).isEmpty());
        assertEquals(after, active());
        verifyNoInteractions(embeddings, github);
    }
}
