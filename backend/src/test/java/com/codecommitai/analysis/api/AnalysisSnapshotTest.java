package com.codecommitai.analysis.api;

import com.codecommitai.codechunk.service.FilePublication;
import com.codecommitai.indexing.service.RepositoryWriter;
import com.codecommitai.repositoryfile.repository.RepositoryFileRepository;
import com.codecommitai.support.PostgresIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class AnalysisSnapshotTest extends PostgresIntegrationTest {
    @Autowired AnalysisSnapshot snapshot;
    @Autowired FilePublication publisher;
    @Autowired RepositoryWriter writer;
    @Autowired RepositoryFileRepository files;
    @MockitoSpyBean JdbcTemplate jdbc;

    private static String sha(String source) throws Exception {
        byte[] bytes = source.getBytes(StandardCharsets.UTF_8);
        var hash = MessageDigest.getInstance("SHA-1");
        hash.update(("blob "+bytes.length+"\0").getBytes(StandardCharsets.US_ASCII));
        return HexFormat.of().formatHex(hash.digest(bytes));
    }
    @Test void repeatableReadSurvivesReplacementBetweenBoundsAndContentUnderOneEpoch() throws Exception {
        UUID repo = newRepository(), file = seedSearchFile(repo,"Clock.java");
        var ticket = writer.begin(repo);
        String first = "class Clock { static int now(){return 1;} }";
        String second = first.replace("1","2");
        var original = files.findById(file).orElseThrow();
        publisher.publish(ticket,publisher.prepare(original,first,sha(first)));
        var initial = snapshot.capture(repo);
        assertTrue(initial.complete());
        assertEquals(first,initial.sources().getFirst().content());
        var active = files.findById(file).orElseThrow();
        active.setPendingGithubSha(sha(second));
        var replacement = publisher.prepare(active,second,sha(second));
        assertEquals(initial,snapshot.capture(repo));
        var counted = new CountDownLatch(1);
        var committed = new CountDownLatch(1);
        doAnswer(call -> {
            Object count = call.callRealMethod();
            counted.countDown();
            assertTrue(committed.await(15,TimeUnit.SECONDS));
            return count;
        }).when(jdbc).queryForObject(contains("select case when count"),eq(Integer.class),any(Object[].class));
        var worker = Executors.newSingleThreadExecutor();
        try {
            var read = worker.submit(() -> snapshot.capture(repo));
            assertTrue(counted.await(15,TimeUnit.SECONDS));
            publisher.publish(ticket,replacement);
            committed.countDown();
            assertEquals(initial,read.get(15,TimeUnit.SECONDS));
        } finally { committed.countDown(); worker.shutdownNow(); }
        var latest = snapshot.capture(repo);
        assertNotEquals(initial.identity(),latest.identity());
        assertEquals(second,latest.sources().getFirst().content());
        publisher.deleteMissing(ticket,List.of(files.findById(file).orElseThrow()));
        assertTrue(snapshot.capture(repo).sources().isEmpty());
    }

    @Test void accountsForStoredCandidatesBeforePublicationAndPolicyFiltering() throws Exception {
        UUID repo = newRepository(), other = newRepository();
        seedSearchFile(other,"Elsewhere.java");
        assertTrue(snapshot.capture(repo).complete());
        var file = seedSearchFile(repo,"Old.java");
        assertFalse(snapshot.capture(repo).complete());
        for (String outcome : List.of("JAVA_FALLBACK","FIXED","EMPTY","JAVA_SYNTAX")) {
            db.update("update repository_files set chunker_version=1,chunking_outcome=? where id=?",outcome,file);
            var capture = snapshot.capture(repo);
            assertFalse(capture.complete());
            assertTrue(capture.sources().isEmpty());
        }
        String content = "class Old {}";
        db.update("update repository_files set content=?, file_size_bytes=?, github_sha=? where id=?",
                content,content.length(),sha(content),file);
        assertTrue(snapshot.capture(repo).complete());
        for (String path : List.of(".ssh/Old.java","../Old.java","wrong/Name.java")) {
            db.update("update repository_files set path=? where id=?",path,file);
            assertFalse(snapshot.capture(repo).complete());
            assertTrue(snapshot.capture(repo).sources().isEmpty());
        }
        db.update("update repository_files set path='Old.java', github_sha=? where id=?",sha("class New {}"),file);
        var mismatched = snapshot.capture(repo);
        assertFalse(mismatched.complete());
        assertTrue(mismatched.sources().isEmpty());
    }

    @Test void extensionOnlyLegacyCandidateCannotDisappearFromCompletenessAssessment() {
        UUID repo = newRepository();
        var id = seedSearchFile(repo, "legacy.txt");
        assertTrue(snapshot.capture(repo).complete());
        db.update("update repository_files set extension=? where id=?", "\t.JaVa\r", id);
        var capture = snapshot.capture(repo);
        assertFalse(capture.complete());
        assertTrue(capture.sources().isEmpty());
    }

    @Test void sqlRejectsOversizeAggregateAndCountWithoutAffectingOtherRepositories() {
        UUID small = newRepository();
        for (int[] sizes : List.of(new int[]{1,1048577},new int[]{9,1048576},new int[]{513,1})) {
            UUID repo = newRepository();
            db.update("""
                    insert into repository_files(repository_id,path,file_name,content)
                    select ?, i||'.java', i||'.java', repeat('a',?) from generate_series(1,?) i
                    """,repo,sizes[1],sizes[0]);
            var error = assertThrows(ResponseStatusException.class,() -> snapshot.capture(repo));
            assertEquals(413,error.getStatusCode().value());
            assertTrue(snapshot.capture(small).complete());
        }
    }
}
