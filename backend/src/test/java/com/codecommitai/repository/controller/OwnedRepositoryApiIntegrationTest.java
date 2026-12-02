package com.codecommitai.repository.controller;

import com.codecommitai.auth.dto.AuthenticatedUser;
import com.codecommitai.auth.dto.UserResponse;
import com.codecommitai.auth.enums.Role;
import com.codecommitai.auth.security.BearerAccount;
import com.codecommitai.auth.security.CurrentUser;
import com.codecommitai.auth.service.JwtService;
import com.codecommitai.github.client.GitHubClient;
import com.codecommitai.github.dto.GitHubBlobResponse;
import com.codecommitai.github.dto.GitHubContentResponse;
import com.codecommitai.github.dto.GitHubRepositoryResponse;
import com.codecommitai.github.dto.GitHubTreeResponse;
import com.codecommitai.github.dto.ImportRepositoryRequest;
import com.codecommitai.github.service.GitHubService;
import com.codecommitai.indexing.service.IndexingService;
import com.codecommitai.repository.entity.Repository;
import com.codecommitai.repository.service.RepositoryOwnershipService;
import com.codecommitai.repository.service.RepositoryService;
import com.codecommitai.support.PostgresIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import tools.jackson.databind.json.JsonMapper;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.greaterThan;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@AutoConfigureMockMvc
class OwnedRepositoryApiIntegrationTest extends PostgresIntegrationTest {
    private static final String PREFIX = "/api/v1";
    private static final String SOURCE = "class Fixture { int value() { return 1; } }";

    @Autowired private MockMvc mvc;
    @Autowired private JwtService tokens;
    @Autowired private IndexingService indexing;
    @Autowired private RepositoryService repositories;
    @Autowired private RepositoryOwnershipService ownership;
    @Autowired private CurrentUser currentUser;

    private final JsonMapper json = JsonMapper.builder().build();

    @Test
    void exactRoutesRequireBearerAuthenticationAndRetiredRoutesAndWrongMethodsStayDenied() throws Exception {
        var account = account();
        var fixture = fixture(account);
        var routes = new java.util.ArrayList<>(resourceRoutes(fixture));
        routes.addAll(List.of(get("/repositories"), post("/repositories"), post("/github/repositories/import")));
        for (var route : routes) {
            perform(route, null).andExpect(status().isUnauthorized());
            perform(route, "Bearer a.b.c").andExpect(status().isUnauthorized());
            perform(new Route(HttpMethod.DELETE, route.path()), account.bearer()).andExpect(status().isForbidden());
        }
        String repo = "/repositories/" + fixture.repo();
        for (var route : List.of(get(repo + "/search"), get(repo + "/chat"), get("/search"),
                post(repo + "/files/download"), get(repo + "/files/discover"), get("/indexing/jobs/" + fixture.job()
                        + "/execute"), get("/unknown"))) {
            perform(route, account.bearer()).andExpect(status().isForbidden());
        }
        verifyNoInteractions(github, embeddings, textProvider);
    }

    @Test
    void concealsForeignMissingAndLegacyResourcesWithoutChangingAnyRowsOrCallingProviders() throws Exception {
        var a = account();
        var b = account();
        var ownedByA = fixture(a);
        var ownedByB = fixture(b);
        var legacy = fixture(null);
        var missing = new Resources(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(),
                UUID.randomUUID().toString());
        var beforeA = snapshot(ownedByA);
        var beforeB = snapshot(ownedByB);
        var beforeLegacy = snapshot(legacy);
        // Run the actual C6 GitHub authorization gate; the inherited mock still keeps the upstream offline.
        var client = useGitHubMetadataAndReadBoundaries();
        for (var account : List.of(a, b)) {
            var foreign = account.equals(a) ? ownedByB : ownedByA;
            for (var resource : List.of(foreign, legacy, missing)) {
                for (var route : resourceRoutes(resource)) {
                    perform(route, account.bearer()).andExpect(status().isNotFound())
                            .andExpect(jsonPath("$.message").value("Resource not found"))
                            .andExpect(jsonPath("$.status").value(404))
                            .andExpect(jsonPath("$.repositoryId").doesNotExist())
                            .andExpect(jsonPath("$.id").doesNotExist());
                }
            }
            perform(post("/files/" + foreign.job() + "/chunks"), account.bearer()).andExpect(status().isNotFound());
            perform(post("/chunks/" + foreign.file() + "/embedding"), account.bearer()).andExpect(status().isNotFound());
        }
        assertEquals(beforeA, snapshot(ownedByA));
        assertEquals(beforeB, snapshot(ownedByB));
        assertEquals(beforeLegacy, snapshot(legacy));
        verifyNoInteractions(client, embeddings, textProvider);
        verify(github, never()).requirePublicSource(any(Repository.class));
        verify(github, never()).getPublicRepositoryTree(any(Repository.class), anyString());
        verify(github, never()).getPublicBlob(any(Repository.class), anyString());
    }

    @Test
    void ownersCanCreateListImportAndReadPublicGitHubRepositories() throws Exception {
        var owner = account();
        var other = fixture(account());
        var client = useGitHubMetadataAndReadBoundaries();
        long upstreamId = uniqueGithubId();
        var creation = Map.of("githubId", upstreamId, "owner", "fixture", "name", "manual", "fullName", "fixture/manual",
                "defaultBranch", "main", "privateRepository", false, "ownerUserId", UUID.randomUUID().toString());
        var body = perform(post("/repositories"), owner.bearer(), creation).andExpect(status().isCreated())
                .andExpect(jsonPath("$.ownerUserId").doesNotExist()).andReturn().getResponse().getContentAsString();
        var id = UUID.fromString(json.readTree(body).get("id").asString());
        assertEquals(owner.id(), db.queryForObject("select owner_user_id from repositories where id=?", UUID.class, id));
        perform(get("/repositories/" + id), owner.bearer()).andExpect(status().isOk());

        long importedId = uniqueGithubId();
        when(client.getRepository("fixture", "imported")).thenReturn(upstream(importedId, "imported", false));
        when(client.getPublicRepositoryTree("fixture", "imported", "main")).thenReturn(treeWith("src/Foo.java", SOURCE));
        when(client.getPublicBlob("fixture", "imported", sha(SOURCE))).thenReturn(blob(SOURCE));
        perform(post("/github/repositories/import"), owner.bearer(), Map.of("owner", "fixture", "repositoryName", "imported"))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.fullName").value("fixture/imported"));
        assertEquals(owner.id(), db.queryForObject("select owner_user_id from repositories where github_id=?",
                UUID.class, importedId));
        for (String suffix : List.of("", "/contents", "/contents/src/Foo.java", "/tree")) {
            perform(get("/github/repositories/fixture/imported" + suffix), owner.bearer()).andExpect(status().isOk());
        }
        perform(get("/repositories"), owner.bearer()).andExpect(status().isOk())
                .andExpect(jsonPath("$[*].fullName", containsInAnyOrder("fixture/manual", "fixture/imported")))
                .andExpect(content().string(not(containsString(other.repo().toString()))));
        perform(post("/github/repositories/import"), account().bearer(),
                Map.of("owner", "fixture", "repositoryName", "imported")).andExpect(status().isConflict())
                .andExpect(jsonPath("$.id").doesNotExist());
        when(client.getRepository("fixture", "private")).thenReturn(upstream(uniqueGithubId(), "private", true));
        perform(post("/github/repositories/import"), owner.bearer(), Map.of("owner", "fixture", "repositoryName", "private"))
                .andExpect(status().isBadRequest());
        verify(client, never()).getRepositoryTree(anyString(), anyString(), anyString());
        verify(client, never()).getBlob(anyString(), anyString(), anyString());
    }

    @Test
    void ownersCanDiscoverRebuildEmbedAndRunJobsWithoutPrivilegedSourceReads() throws Exception {
        var owner = account();
        var f = fixture(owner);
        String repo = "/repositories/" + f.repo();
        String replacement = "class Replacement { int value() { return 2; } }";
        var tree = treeWith("New.java", replacement);
        when(github.getPublicRepositoryTree(any(Repository.class), eq("main"))).thenReturn(tree);
        when(github.getPublicBlob(any(Repository.class), eq(sha(replacement)))).thenReturn(blob(replacement));
        perform(post(repo + "/files/discover"), owner.bearer()).andExpect(status().isOk())
                .andExpect(jsonPath("$[0].path").value("New.java")).andExpect(jsonPath("$[0].content").doesNotExist());
        perform(post(repo + "/java-upgrade"), owner.bearer()).andExpect(status().isOk())
                .andExpect(jsonPath("$[0].path").value("Original.java"));
        perform(post("/chunks/" + f.chunk() + "/embedding"), owner.bearer()).andExpect(status().isOk())
                .andExpect(jsonPath("$.dimensions").value(1536));
        perform(post("/files/" + f.file() + "/chunks"), owner.bearer()).andExpect(status().isOk())
                .andExpect(jsonPath("$.chunksCreated", greaterThan(0)));
        perform(post(repo + "/chunks"), owner.bearer()).andExpect(status().isOk());
        perform(post(repo + "/embeddings"), owner.bearer()).andExpect(status().isOk())
                .andExpect(jsonPath("$.embeddingsGenerated", greaterThan(0)));
        var queued = perform(post("/indexing/repositories/" + f.repo()), owner.bearer())
                .andExpect(status().isAccepted()).andExpect(jsonPath("$.status").value("PENDING"))
                .andReturn().getResponse().getContentAsString();
        String job = json.readTree(queued).get("id").asString();
        perform(get("/indexing/repositories/" + f.repo() + "/jobs"), owner.bearer())
                .andExpect(status().isOk()).andExpect(jsonPath("$[*].id", hasItem(job)));
        perform(get("/indexing/jobs/" + job), owner.bearer()).andExpect(status().isOk());
        clearInvocations(github);
        perform(post("/indexing/jobs/" + job + "/execute"), owner.bearer()).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("COMPLETED"));
        perform(post("/indexing/jobs/" + job + "/execute"), owner.bearer()).andExpect(status().isConflict());
        assertEquals(List.of("New.java"), db.queryForList(
                "select path from repository_files where repository_id=?", String.class, f.repo()));
        var calls = inOrder(github);
        calls.verify(github).requirePublicSource(any(Repository.class));
        calls.verify(github).getPublicRepositoryTree(any(Repository.class), eq("main"));
        calls.verify(github).getPublicBlob(any(Repository.class), eq(sha(replacement)));
        calls.verify(github).requirePublicSource(any(Repository.class));
        verify(github, never()).getRepositoryTree(anyString(), anyString(), anyString());
        verify(github, never()).getBlob(anyString(), anyString(), anyString());
    }

    @Test
    void visibilityLossOrIdentityChangePreventsPublicationAndProviderCalls() throws Exception {
        var owner = account();
        var f = fixture(owner);
        var client = useGitHubMetadataAndReadBoundaries();
        long githubId = db.queryForObject("select github_id from repositories where id=?", Long.class, f.repo());
        when(client.getRepository("fixture", f.name())).thenReturn(
                upstream(githubId + 1, f.name(), false), upstream(githubId, f.name(), false),
                upstream(githubId, f.name(), true));
        String newSource = "class Added {}";
        when(client.getPublicRepositoryTree("fixture", f.name(), "main")).thenReturn(treeWith("New.java", newSource));
        when(client.getPublicBlob("fixture", f.name(), sha(newSource))).thenReturn(blob(newSource));
        String initial = indexedRows(f);
        perform(post("/repositories/" + f.repo() + "/files/discover"), owner.bearer())
                .andExpect(status().isNotFound());
        verify(client, never()).getPublicRepositoryTree(anyString(), anyString(), anyString());
        perform(post("/indexing/jobs/" + f.job() + "/execute"), owner.bearer()).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Resource not found"));
        assertEquals(initial, indexedRows(f));
        assertEquals("FAILED", indexing.getJob(f.job()).getStatus());
        assertEquals("Indexing failed", indexing.getJob(f.job()).getErrorMessage());
        verify(client).getPublicBlob("fixture", f.name(), sha(newSource));
        verify(client, never()).getBlob(anyString(), anyString(), anyString());
        verifyNoInteractions(embeddings, textProvider);
    }

    @Test
    void authorizedPublicExecutionCanRunWithoutAnHttpSecurityContext() throws Exception {
        var owner = account();
        var f = fixture(owner);
        when(github.getPublicRepositoryTree(any(Repository.class), eq("main"))).thenReturn(
                treeWith("Original.java", SOURCE));
        UUID authorizedRepository;
        var principal = new BearerAccount(new UserResponse(owner.id(), "Fixture", "fixture@example.com",
                Role.USER, Instant.EPOCH));
        SecurityContextHolder.getContext().setAuthentication(
                UsernamePasswordAuthenticationToken.authenticated(principal, null, List.of()));
        try {
            authorizedRepository = ownership.requireOwnedJob(f.job()).getRepository().getId();
        } finally {
            SecurityContextHolder.clearContext();
        }
        var workers = Executors.newSingleThreadExecutor();
        try {
            var runner = workers.submit(() -> {
                assertNull(SecurityContextHolder.getContext().getAuthentication());
                return indexing.executePublicIndexing(f.job(), authorizedRepository).getStatus();
            });
            assertEquals("COMPLETED", runner.get(15, TimeUnit.SECONDS));
        } finally {
            workers.shutdownNow();
            assertTrue(workers.awaitTermination(10, TimeUnit.SECONDS));
        }
        verify(github, never()).getRepositoryTree(anyString(), anyString(), anyString());
    }

    @Test
    void directSourceUsesSafeTreeMetadataAndChecksDecodedFileBeforeReturning() throws Exception {
        var owner = account();
        var f = fixture(owner);
        var client = useGitHubMetadataAndReadBoundaries();
        long id = db.queryForObject("select github_id from repositories where id=?", Long.class, f.repo());
        when(client.getRepository("fixture", f.name())).thenReturn(upstream(id, f.name(), false));
        String unsafe = "password=\"nonfunctional-blob-value\"";
        var entries = new GitHubTreeResponse.TreeEntry[]{
                new GitHubTreeResponse.TreeEntry("Safe.java", "100644", "blob", (long) SOURCE.length(),
                        sha(SOURCE), "https://fixture.invalid/unfiltered"),
                new GitHubTreeResponse.TreeEntry("Unsafe.java", "100644", "blob", (long) unsafe.length(), sha(unsafe), null),
                new GitHubTreeResponse.TreeEntry(".env.local", "100644", "blob", 2L, "prohibited", null),
                new GitHubTreeResponse.TreeEntry("Link.java", "120000", "blob", 2L, "symlink", null),
                new GitHubTreeResponse.TreeEntry("Module", "160000", "commit", null, "submodule", null)};
        when(client.getPublicRepositoryTree("fixture", f.name(), "main"))
                .thenReturn(new GitHubTreeResponse("fixture-tree", entries, false));
        when(client.getPublicBlob("fixture", f.name(), sha(SOURCE))).thenReturn(blob(SOURCE));
        when(client.getPublicBlob("fixture", f.name(), sha(unsafe))).thenReturn(blob(unsafe));
        String githubPath = "/github/repositories/fixture/" + f.name();
        perform(get(githubPath + "/contents"), owner.bearer()).andExpect(status().isOk())
                .andExpect(jsonPath("$[*].path", containsInAnyOrder("Safe.java", "Unsafe.java")))
                .andExpect(content().string(not(containsString("fixture.invalid"))));
        perform(get(githubPath + "/tree"), owner.bearer()).andExpect(status().isOk())
                .andExpect(jsonPath("$.tree[*].path", containsInAnyOrder("Safe.java", "Unsafe.java")))
                .andExpect(content().string(not(containsString("fixture.invalid"))));
        perform(get(githubPath + "/contents/.env.local"), owner.bearer()).andExpect(status().isNotFound());
        perform(get(githubPath + "/contents/Link.java"), owner.bearer()).andExpect(status().isNotFound());
        perform(get(githubPath + "/contents/Unsafe.java"), owner.bearer()).andExpect(status().isNotFound())
                .andExpect(content().string(not(containsString("nonfunctional-blob-value"))));
        perform(get(githubPath + "/contents/Safe.java"), owner.bearer()).andExpect(status().isOk())
                .andExpect(jsonPath("$[0].path").value("Safe.java"));
        verify(client, never()).getPublicBlob(eq("fixture"), eq(f.name()), eq("prohibited"));
        verify(client, never()).getBlob(anyString(), anyString(), anyString());
    }

    private GitHubClient useGitHubMetadataAndReadBoundaries() {
        var client = mock(GitHubClient.class);
        var real = new GitHubService(client, repositories, currentUser, ownership);
        when(github.getRepository(anyString(), anyString())).thenAnswer(c -> real.getRepository(c.getArgument(0), c.getArgument(1)));
        when(github.getContents(anyString(), anyString(), anyString())).thenAnswer(c ->
                real.getContents(c.getArgument(0), c.getArgument(1), c.getArgument(2)));
        when(github.getOwnedRepositoryTree(anyString(), anyString(), anyString())).thenAnswer(c ->
                real.getOwnedRepositoryTree(c.getArgument(0), c.getArgument(1), c.getArgument(2)));
        when(github.importRepository(any(ImportRepositoryRequest.class))).thenAnswer(c -> real.importRepository(c.getArgument(0)));
        when(github.requirePublicSource(any(Repository.class))).thenAnswer(c -> real.requirePublicSource(c.getArgument(0)));
        when(github.getPublicRepositoryTree(any(Repository.class), anyString())).thenAnswer(c ->
                real.getPublicRepositoryTree(c.getArgument(0), c.getArgument(1)));
        when(github.getPublicBlob(any(Repository.class), anyString())).thenAnswer(c ->
                real.getPublicBlob(c.getArgument(0), c.getArgument(1)));
        return client;
    }

    private void analysisFile(UUID repo, String path, String source) throws Exception {
        db.update("""
                insert into repository_files(repository_id,path,file_name,content,file_size_bytes,github_sha,chunker_version,chunking_outcome)
                values (?,?,?,?,?,?,1,'JAVA_SYNTAX')
                """, repo,path,path,source,source.getBytes(StandardCharsets.UTF_8).length,sha(source));
    }

    private String selector(tools.jackson.databind.JsonNode graph, String qualified) {
        for (var node : graph.get("nodes")) if (node.get("qualified").asString().equals(qualified))
            return node.get("id").asString();
        throw new AssertionError("Expected node unavailable");
    }

    @Test void storedGraphAndImpactShareEvidenceSelectorsAndCoverage() throws Exception {
        var owner = account();
        var fixture = fixture(owner);
        UUID repo = fixture.repo();
        db.update("delete from repository_files where repository_id=?",repo);
        var deps = get("/repositories/"+repo+"/dependencies");
        var impact = post("/repositories/"+repo+"/impact-analysis");
        perform(deps,owner.bearer()).andExpect(jsonPath("$.coverage.status").value("EMPTY"));
        analysisFile(repo,"Clock.java","final class Clock { static long now(){ return 0L; } }");
        String invoice = "final class Invoice { static long due(){ return Clock.now(); } }";
        analysisFile(repo,"Invoice.java",invoice);
        analysisFile(repo,"Reminder.java","final class Reminder { long deadline(){ return Invoice.due(); } }");
        var before = perform(deps,owner.bearer()).andExpect(status().isOk())
                .andExpect(jsonPath("$.coverage.resolved").value(2))
                .andExpect(content().string(not(containsString("return 0L")))).andReturn().getResponse().getContentAsString();
        var graph = json.readTree(before);
        var foreignOwner = account();
        var foreign = fixture(foreignOwner);
        db.update("delete from repository_files where repository_id=?",foreign.repo());
        analysisFile(foreign.repo(),"Clock.java","class Clock { static int now(){return 1;} }");
        var foreignGraph = json.readTree(perform(get("/repositories/"+foreign.repo()+"/dependencies"),foreignOwner.bearer())
                .andReturn().getResponse().getContentAsString());
        perform(deps,owner.bearer()).andExpect(content().string(before));
        String snapshot = graph.get("snapshot").asString(), now = selector(graph,"Clock.now()");
        var request = Map.of("snapshot",snapshot,"node",now);
        var foreignSelection = Map.of("snapshot",foreignGraph.get("snapshot").asString(),
                "node",selector(foreignGraph,"Clock.now()"));
        perform(impact,owner.bearer(),foreignSelection).andExpect(status().isConflict());
        perform(impact,foreignOwner.bearer(),request).andExpect(status().isNotFound());
        perform(impact,owner.bearer(),request).andExpect(status().isOk())
                .andExpect(jsonPath("$.direct[0].node.qualified").value("Invoice.due()"))
                .andExpect(jsonPath("$.direct[0].distance").value(1))
                .andExpect(jsonPath("$.indirect[0].distance").value(2))
                .andExpect(jsonPath("$.indirect[0].confidence").value("CONFIRMED"))
                .andExpect(jsonPath("$.indirect[0].path[0].from").value(selector(graph,"Reminder.deadline()")))
                .andExpect(jsonPath("$.indirect[0].path[0].to").value(selector(graph,"Invoice.due()")))
                .andExpect(jsonPath("$.indirect[0].path[1].to").value(now))
                .andExpect(jsonPath("$.indirect[0].path[1].range.column").value(invoice.indexOf("Clock.now()")+1))
                .andExpect(jsonPath("$.relatedFiles",containsInAnyOrder("Invoice.java","Reminder.java")))
                .andExpect(jsonPath("$.status").value("EXHAUSTED"));
        perform(impact,owner.bearer(),Map.of("snapshot",snapshot,"node",selector(graph,"Clock.java")))
                .andExpect(jsonPath("$.indirect[0].path[0].kind").value("DEPENDS_ON"));
        perform(get(deps.path()+"?view=FILE&kind=CALLS"),owner.bearer()).andExpect(jsonPath("$.edges.length()").value(2))
                .andExpect(jsonPath("$.edges[0].contribution").value("CALLS"));
        perform(get(deps.path()+"?node="+now+"&snapshot="+snapshot+"&direction=REVERSE"),owner.bearer())
                .andExpect(jsonPath("$.edges.length()").value(1)).andExpect(jsonPath("$.edges[0].to").value(now));
        perform(get(deps.path()+"?node="+now+"&snapshot="+snapshot),owner.bearer()).andExpect(jsonPath("$.edges.length()").value(0));
        perform(get(deps.path()+"?limit=1"),owner.bearer()).andExpect(jsonPath("$.limited").value(true))
                .andExpect(jsonPath("$.nodes.length()").value(1)).andExpect(jsonPath("$.edges.length()").value(0));
        perform(impact,owner.bearer(),Map.of("node",selector(foreignGraph,"Clock.now()"),"snapshot",snapshot))
                .andExpect(status().isNotFound());
        perform(impact,owner.bearer(),Map.of("node","ghp_"+"Z".repeat(36),"snapshot",snapshot))
                .andExpect(status().isBadRequest()).andExpect(content().string(not(containsString("ghp_"))));
        String unsafe = "class Invoice { /* ghp_" + "Z".repeat(36) + " */ }";
        db.update("update repository_files set content=?,github_sha=?,file_size_bytes=? where repository_id=? and path='Invoice.java'",
                unsafe,sha(unsafe),unsafe.length(),repo);
        var incomplete = json.readTree(perform(deps,owner.bearer()).andExpect(jsonPath("$.coverage.status").value("INCOMPLETE"))
                .andExpect(jsonPath("$.edges.length()").value(0)).andExpect(content().string(not(containsString("Invoice"))))
                .andReturn().getResponse().getContentAsString());
        perform(impact,owner.bearer(),request).andExpect(status().isConflict());
        perform(impact,owner.bearer(),Map.of("node",now,"snapshot",incomplete.get("snapshot").asString()))
                .andExpect(jsonPath("$.status").value("INCOMPLETE")).andExpect(jsonPath("$.indirect.length()").value(0));
        db.update("update repository_files set content=?,github_sha=?,file_size_bytes=?,chunking_outcome='JAVA_FALLBACK' where repository_id=? and path='Invoice.java'",
                invoice,sha(invoice),invoice.length(),repo);
        perform(deps,owner.bearer()).andExpect(jsonPath("$.coverage.limitations[0]").value("UNSUPPORTED_JAVA"));
        String malformed = "class InvisibleSyntaxDetail {";
        db.update("update repository_files set content=?,github_sha=?,file_size_bytes=?,chunking_outcome='JAVA_SYNTAX' where repository_id=? and path='Invoice.java'",
                malformed,sha(malformed),malformed.length(),repo);
        perform(deps,owner.bearer()).andExpect(jsonPath("$.coverage.bindingsAvailable").value(false))
                .andExpect(content().string(not(containsString("InvisibleSyntaxDetail"))));
        db.update("delete from repository_files where repository_id=? and path='Invoice.java'",repo);
        analysisFile(repo,"Tool.java","class Tool { static void use(int n){} }");
        analysisFile(repo,"Caller.java","class Caller { void f(){ Tool.use(1); } }");
        perform(get(deps.path()+"?kind=CALLS"),owner.bearer()).andExpect(jsonPath("$.edges.length()").value(0));
        perform(get(deps.path()+"?view=FILE&includeHeuristic=true&kind=CALLS"),owner.bearer())
                .andExpect(jsonPath("$.edges.length()").value(1)).andExpect(jsonPath("$.edges[0].confidence").value("HEURISTIC"));
        perform(impact,owner.bearer(),Map.of("snapshot",snapshot,"node","Clock.now()"))
                .andExpect(status().isBadRequest());
        perform(impact,owner.bearer(),Map.of("snapshot",snapshot,"node",now,"source","untrusted"))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(embeddings,textProvider);
    }

    @Test void screensQualifiedNamesAssembledFromIndividuallySafeSourceTokens() throws Exception {
        var owner = account();
        var f = fixture(owner);
        String source = "package eyJFixture; class Outer { class SyntheticInner {} }";
        assertTrue(com.codecommitai.security.source.SensitiveSourcePolicy.safeSource("Outer.java",source));
        analysisFile(f.repo(),"Outer.java",source);
        perform(get("/repositories/"+f.repo()+"/dependencies"),owner.bearer())
                .andExpect(status().is(422)).andExpect(content().string(not(containsString("eyJFixture"))));
    }

    @Autowired private org.springframework.security.oauth2.jwt.JwtEncoder encoder;
    @Autowired private com.codecommitai.auth.config.JwtProperties jwtProperties;

    @Test void bothAnalysisReadsRejectExpiredAndInactiveAccountsAndPrivateRepositories() throws Exception {
        var owner = account();
        var f = fixture(owner);
        var oldTokens = new JwtService(encoder,jwtProperties,java.time.Clock.fixed(Instant.EPOCH,java.time.ZoneOffset.UTC));
        var expired = "Bearer "+oldTokens.issue(new AuthenticatedUser(owner.id(),"fixture@example.com",Role.USER)).accessToken();
        var disabled = account();
        var deleted = account();
        db.update("update users set enabled=false where id=?",disabled.id());
        db.update("delete from users where id=?",deleted.id());
        doThrow(new com.codecommitai.exception.ResourceNotFoundException("Unavailable")).when(github).requirePublicSource(any());
        for (var route : List.of(get("/repositories/"+f.repo()+"/dependencies"),post("/repositories/"+f.repo()+"/impact-analysis"))) {
            for (var denied : List.of(expired,disabled.bearer(),deleted.bearer()))
                perform(route,denied).andExpect(status().isUnauthorized());
            perform(route,owner.bearer()).andExpect(status().isNotFound());
        }
        verify(github,times(2)).requirePublicSource(any());
        verifyNoMoreInteractions(github);
        verifyNoInteractions(embeddings,textProvider);
    }

    private List<Route> resourceRoutes(Resources resource) {
        String repo = "/repositories/" + resource.repo();
        String githubPath = "/github/repositories/fixture/" + resource.name();
        return List.of(get(repo), get(githubPath), get(githubPath + "/contents"), get(githubPath + "/contents/src/Foo.java"),
                get(githubPath + "/tree"), get(repo + "/dependencies"), post(repo + "/impact-analysis"),
                post(repo + "/files/discover"), post(repo + "/chunks"), post(repo + "/java-upgrade"),
                post("/files/" + resource.file() + "/chunks"), post(repo + "/embeddings"),
                post("/chunks/" + resource.chunk() + "/embedding"), post("/indexing" + repo),
                get("/indexing" + repo + "/jobs"), get("/indexing/jobs/" + resource.job()),
                post("/indexing/jobs/" + resource.job() + "/execute"));
    }

    @Test
    void legacyJobDiagnosticsStaySanitizedForOwnedReadAndList() throws Exception {
        var owner = account();
        var fixture = fixture(owner);
        String diagnostic = "synthetic historical provider diagnostic";
        db.update("update indexing_jobs set status='FAILED', error_message=? where id=?", diagnostic, fixture.job());

        perform(get("/indexing/jobs/" + fixture.job()), owner.bearer()).andExpect(status().isOk())
                .andExpect(jsonPath("$.errorMessage").value("Indexing failed"))
                .andExpect(content().string(not(containsString(diagnostic))));
        perform(get("/indexing/repositories/" + fixture.repo() + "/jobs"), owner.bearer())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].errorMessage").value("Indexing failed"))
                .andExpect(content().string(not(containsString(diagnostic))));
        perform(get("/indexing/jobs/" + fixture.job()), account().bearer()).andExpect(status().isNotFound())
                .andExpect(content().string(not(containsString(diagnostic))));
        assertEquals(diagnostic, db.queryForObject("select error_message from indexing_jobs where id=?",
                String.class, fixture.job()));
    }

    private ResultActions perform(Route route, String bearer) throws Exception {
        return perform(route, bearer, null);
    }

    private ResultActions perform(Route route, String bearer, Object body) throws Exception {
        var request = request(route.method(), PREFIX + route.path());
        if (bearer != null) request.header(HttpHeaders.AUTHORIZATION, bearer);
        if (body == null && route.path().endsWith("/impact-analysis")) body = Map.of();
        if (body != null) request.contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body));
        return mvc.perform(request);
    }

    private Resources fixture(Account account) throws Exception {
        UUID repo = UUID.randomUUID();
        String name = repo.toString();
        db.update("""
                insert into repositories(id,github_id,owner,name,full_name,default_branch,owner_user_id)
                values (?,?,'fixture',?,?,'main',?)
                """, repo, uniqueGithubId(), name, "fixture/" + name, account == null ? null : account.id());
        UUID file = seedSearchFile(repo, "Original.java");
        db.update("update repository_files set content=?,github_sha=?,extension='java' where id=?", SOURCE, sha(SOURCE), file);
        UUID chunk = db.queryForObject("select id from code_chunks where repository_file_id=?", UUID.class, file);
        UUID job = indexing.startIndexing(repo).getId();
        return new Resources(repo, file, chunk, job, name);
    }

    private Account account() {
        String email = UUID.randomUUID() + "@example.com";
        var id = db.queryForObject("insert into users(email,password_hash,display_name) values (?,'fixture-hash','Fixture') returning id",
                UUID.class, email);
        return new Account(id, "Bearer " + tokens.issue(new AuthenticatedUser(id, email, Role.USER)).accessToken());
    }

    private Map<String, Object> snapshot(Resources f) {
        var result = new LinkedHashMap<>(db.queryForMap("""
                select writer_epoch, (select count(*) from indexing_jobs where repository_id=r.id) as jobs,
                (select to_jsonb(j)::text from indexing_jobs j where j.id=?) as job
                from repositories r where r.id=?
                """, f.job(), f.repo()));
        result.put("indexed", indexedRows(f));
        return result;
    }

    private String indexedRows(Resources f) {
        return db.queryForObject("""
                select jsonb_build_array(to_jsonb(f),to_jsonb(c),to_jsonb(e))::text from repository_files f
                join code_chunks c on c.repository_file_id=f.id join embeddings e on e.code_chunk_id=c.id where f.id=?
                """, String.class, f.file());
    }

    private long uniqueGithubId() { return UUID.randomUUID().getLeastSignificantBits(); }

    private GitHubRepositoryResponse upstream(long upstreamId, String name, boolean privateRepo) {
        return new GitHubRepositoryResponse(upstreamId, name, "fixture/" + name, "Test fixture", null, "main", privateRepo,
                new GitHubRepositoryResponse.Owner("fixture"));
    }

    private GitHubTreeResponse treeWith(String path, String source) throws Exception {
        return new GitHubTreeResponse("fixture-tree", new GitHubTreeResponse.TreeEntry[]{
                new GitHubTreeResponse.TreeEntry(path, "100644", "blob", (long) source.length(), sha(source), null)}, false);
    }

    private GitHubBlobResponse blob(String source) throws Exception {
        return new GitHubBlobResponse(Base64.getEncoder().encodeToString(source.getBytes(StandardCharsets.UTF_8)),
                "base64", sha(source), (long) source.length());
    }

    private String sha(String source) throws Exception {
        var digest = MessageDigest.getInstance("SHA-1");
        byte[] bytes = source.getBytes(StandardCharsets.UTF_8);
        digest.update(("blob " + bytes.length + "\0").getBytes(StandardCharsets.US_ASCII));
        return HexFormat.of().formatHex(digest.digest(bytes));
    }

    private Route get(String path) { return new Route(HttpMethod.GET, path); }
    private Route post(String path) { return new Route(HttpMethod.POST, path); }
    private record Route(HttpMethod method, String path) {}
    private record Account(UUID id, String bearer) {}
    private record Resources(UUID repo, UUID file, UUID chunk, UUID job, String name) {}
}
