package com.codecommitai.search.controller;

import com.codecommitai.auth.config.JwtProperties;
import com.codecommitai.auth.dto.AuthenticatedUser;
import com.codecommitai.auth.enums.Role;
import com.codecommitai.auth.security.CurrentUser;
import com.codecommitai.auth.service.JwtService;
import com.codecommitai.exception.ResourceNotFoundException;
import com.codecommitai.github.client.GitHubClient;
import com.codecommitai.github.dto.GitHubRepositoryResponse;
import com.codecommitai.github.service.GitHubService;
import com.codecommitai.repository.entity.Repository;
import com.codecommitai.repository.service.RepositoryOwnershipService;
import com.codecommitai.repository.service.RepositoryService;
import com.codecommitai.support.PostgresIntegrationTest;
import com.codecommitai.search.service.KeywordSearchService;
import com.codecommitai.security.source.StoredEvidencePolicy;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import java.time.Clock;
import java.time.Duration;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@AutoConfigureMockMvc
class SearchChatSecurityIntegrationTest extends PostgresIntegrationTest {
    private static final String ROOT = "/api/v1/repositories/";
    private static final String QUERY = "needle";
    private static final String OWNED = "class OwnerEvidence { String data = \"needle\"; }";
    private static final String OTHER = "class ForeignEvidence { String data = \"needle\"; }";
    private static final String LEGACY = "class LegacyEvidence { String data = \"needle\"; }";

    @Autowired private MockMvc mvc;
    @Autowired private JwtService tokens;
    @Autowired private JwtEncoder encoder;
    @Autowired private JwtProperties jwtProperties;
    @Autowired private RepositoryService repositories;
    @Autowired private RepositoryOwnershipService ownership;
    @Autowired private CurrentUser currentUser;
    @Autowired private KeywordSearchService keyword;
    @Autowired private StoredEvidencePolicy evidence;
    @Autowired @Qualifier("requestMappingHandlerMapping") private RequestMappingHandlerMapping routes;

    @Test
    void sqlScopesEveryModeBeforeRankingAndLimitingEvenWithStrongerCompetitors() throws Exception {
        var owner = account();
        var other = account();
        UUID repo = repository(owner);
        UUID secondOwned = repository(owner);
        UUID foreign = repository(other);
        UUID legacy = repository(null);
        seed(repo, OWNED, false);
        seed(secondOwned, "class OtherOwnedRepository { String test = \"needle\"; }", true);
        seed(foreign, OTHER, true);
        seed(legacy, LEGACY, true);
        when(embeddings.generateEmbedding(QUERY)).thenReturn(vector(false));

        for (String mode : List.of("keyword", "semantic", "hybrid")) {
            String score = mode.equals("semantic") ? "cosineDistance" : "score";
            var weaker = mvc.perform(search(repo, mode, bearer(owner))).andExpect(status().isOk())
                    .andExpect(jsonPath("$.length()").value(1))
                    .andExpect(jsonPath("$[0].content").value(OWNED))
                    .andExpect(jsonPath("$[0].repositoryId").doesNotExist())
                    .andReturn().getResponse().getContentAsString();
            var stronger = mvc.perform(search(foreign, mode, bearer(other))).andExpect(status().isOk())
                    .andExpect(jsonPath("$[0].content").value(OTHER))
                    .andExpect(jsonPath("$[0].repositoryId").doesNotExist())
                    .andReturn().getResponse().getContentAsString();
            var json = tools.jackson.databind.json.JsonMapper.builder().build();
            double ownedScore = json.readTree(weaker).get(0).get(score).asDouble();
            double foreignScore = json.readTree(stronger).get(0).get(score).asDouble();
            assertTrue(mode.equals("semantic") ? foreignScore < ownedScore : foreignScore > ownedScore, mode);
        }
        verify(github, times(6)).requirePublicSource(any(Repository.class));
    }

    @Test
    void chatPromptAndCitationsContainOnlyScopedEvidenceAndEmptyScopeDoesNotFallBack() throws Exception {
        var owner = account();
        UUID repo = repository(owner);
        seed(repo, OWNED, false);
        seed(repository(account()), OTHER, true);
        seed(repository(null), LEGACY, true);
        UUID empty = repository(owner);
        when(embeddings.generateEmbedding(QUERY)).thenReturn(vector(false));
        when(textProvider.generateText(anyString())).thenReturn("Authorized [S1]. Fabricated [S999].");

        mvc.perform(chat(repo, bearer(owner))).andExpect(status().isOk())
                .andExpect(jsonPath("$.answer").value("Authorized [S1]. Fabricated (unverified source)."))
                .andExpect(jsonPath("$.sources.length()").value(1))
                .andExpect(jsonPath("$.sources[0].filePath").value("Same.java"))
                .andExpect(jsonPath("$.sources[0].sourceId").value("S1"));
        var prompt = ArgumentCaptor.forClass(String.class);
        verify(textProvider).generateText(prompt.capture());
        assertTrue(prompt.getValue().contains(OWNED));
        assertFalse(prompt.getValue().contains("ForeignEvidence"));
        assertFalse(prompt.getValue().contains("LegacyEvidence"));

        for (String mode : List.of("keyword", "semantic", "hybrid")) {
            mvc.perform(search(empty, mode, bearer(owner))).andExpect(status().isOk())
                    .andExpect(content().json("[]"));
        }
        mvc.perform(chat(empty, bearer(owner))).andExpect(status().isOk())
                .andExpect(jsonPath("$.answer").value("Insufficient repository evidence to answer this question."))
                .andExpect(jsonPath("$.sources.length()").value(0));
        verifyNoMoreInteractions(textProvider);
    }

    @Test
    void concealsMissingForeignAndLegacyBeforeSourceChecksOrProviders() throws Exception {
        var a = account();
        var b = account();
        UUID ownedByA = repository(a);
        UUID ownedByB = repository(b);
        UUID legacy = repository(null);
        seed(ownedByA, OWNED, false);
        seed(ownedByB, OTHER, true);
        seed(legacy, LEGACY, true);
        for (var identity : List.of(a, b)) {
            UUID foreign = a.equals(identity) ? ownedByB : ownedByA;
            for (UUID repo : List.of(foreign, legacy, UUID.randomUUID())) {
                for (String mode : List.of("keyword", "semantic", "hybrid")) {
                    mvc.perform(search(repo, mode, bearer(identity))).andExpect(status().isNotFound())
                            .andExpect(jsonPath("$.message").value("Resource not found"));
                }
                mvc.perform(chat(repo, bearer(identity))).andExpect(status().isNotFound())
                        .andExpect(jsonPath("$.message").value("Resource not found"));
            }
        }
        verifyNoInteractions(github, embeddings, textProvider);
    }

    @Test
    void rejectsAnonymousInvalidExpiredDisabledAndDeletedAccountsAndRetiredRoutes() throws Exception {
        var active = account();
        var disabled = account();
        var deleted = account();
        String disabledToken = bearer(disabled);
        String deletedToken = bearer(deleted);
        db.update("update users set enabled=false where id=?", disabled.id());
        db.update("delete from users where id=?", deleted.id());
        var expired = new JwtService(encoder, jwtProperties, Clock.offset(Clock.systemUTC(), Duration.ofHours(-1)));
        UUID repo = repository(active);
        for (String token : Arrays.asList(null, "Bearer a.b.c", "Bearer " + expired.issue(active).accessToken(),
                disabledToken, deletedToken)) {
            mvc.perform(search(repo, "hybrid", token)).andExpect(status().isUnauthorized());
            mvc.perform(chat(repo, token)).andExpect(status().isUnauthorized());
        }
        assertTrue(routes.getHandlerMethods().keySet().stream()
                .noneMatch(mapping -> mapping.getPatternValues().contains("/api/v1/search")));
        for (var denied : List.of(get("/api/v1/search"), post("/api/v1/search"), get("/api/v1/search/semantic"),
                get(ROOT + repo + "/search"), get(ROOT + repo + "/chat"), post(ROOT + repo + "/files/download"),
                post("/api/v1/unknown"))) {
            mvc.perform(denied).andExpect(status().isUnauthorized());
            mvc.perform(auth(denied, bearer(active))).andExpect(status().isForbidden());
        }
        verifyNoInteractions(github, embeddings, textProvider);
    }

    @Test
    void cachedSourceFailsClosedOnVisibilityIdentityNotFoundOrUpstreamFailure() throws Exception {
        var owner = account();
        UUID repo = repository(owner);
        UUID file = seed(repo, OWNED, false);
        UUID chunk = db.queryForObject("select id from code_chunks where repository_file_id=?", UUID.class, file);
        var client = mock(GitHubClient.class);
        var real = new GitHubService(client, repositories, currentUser, ownership);
        when(github.requirePublicSource(any(Repository.class))).thenAnswer(call -> real.requirePublicSource(call.getArgument(0)));
        long githubId = db.queryForObject("select github_id from repositories where id=?", Long.class, repo);
        String name = repo.toString();
        when(client.getRepository("fixture", name)).thenReturn(upstream(githubId, name, true));
        for (var call : List.of(search(repo, "hybrid", bearer(owner)), chat(repo, bearer(owner)),
                auth(post(ROOT + repo + "/chunks"), bearer(owner)), auth(post(ROOT + repo + "/java-upgrade"), bearer(owner)),
                auth(post(ROOT + repo + "/embeddings"), bearer(owner)),
                auth(post("/api/v1/files/" + file + "/chunks"), bearer(owner)),
                auth(post("/api/v1/chunks/" + chunk + "/embedding"), bearer(owner)))) {
            mvc.perform(call).andExpect(status().isNotFound()).andExpect(jsonPath("$.message").value("Resource not found"));
        }
        when(client.getRepository("fixture", name)).thenReturn(upstream(githubId + 1, name, false));
        mvc.perform(search(repo, "keyword", bearer(owner))).andExpect(status().isNotFound());
        when(client.getRepository("fixture", name)).thenThrow(new ResourceNotFoundException("synthetic upstream detail"));
        mvc.perform(chat(repo, bearer(owner))).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Resource not found"));
        doThrow(new IllegalStateException("synthetic upstream credential")).when(client).getRepository("fixture", name);
        mvc.perform(search(repo, "semantic", bearer(owner))).andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.message").value("Request could not be completed"))
                .andExpect(content().string(not(containsString("synthetic upstream credential"))));
        assertEquals(0L, db.queryForObject("select writer_epoch from repositories where id=?", Long.class, repo));
        verifyNoInteractions(embeddings, textProvider);
    }

    @Test
    void wholeFileEvidenceBlocksLegacyUnsafeAndProhibitedPathsAcrossSearchChatAndMaintenance() throws Exception {
        var owner = account();
        UUID repo = repository(owner);
        UUID file = seed(repo, OWNED, false);
        // The retrieved fragment is harmless on its own. The complete stored file is not.
        db.update("update repository_files set content=? where id=?",
                OWNED + "\n-----BEGIN PRIVATE KEY-----\nnonfunctional\n", file);
        UUID prohibited = seed(repo, OTHER, true, "nested/.env.local");
        UUID chunk = db.queryForObject("select id from code_chunks where repository_file_id=?", UUID.class, file);
        when(embeddings.generateEmbedding(QUERY)).thenReturn(vector(false));
        for (String mode : List.of("keyword", "semantic", "hybrid")) {
            mvc.perform(search(repo, mode, bearer(owner))).andExpect(status().isOk())
                    .andExpect(content().json("[]"));
        }
        mvc.perform(chat(repo, bearer(owner))).andExpect(status().isOk())
                .andExpect(jsonPath("$.sources.length()").value(0));
        mvc.perform(auth(post("/api/v1/files/" + file + "/chunks"), bearer(owner)))
                .andExpect(status().isNotFound());
        mvc.perform(auth(post("/api/v1/chunks/" + chunk + "/embedding"), bearer(owner)))
                .andExpect(status().isNotFound());
        mvc.perform(auth(post(ROOT + repo + "/embeddings"), bearer(owner))).andExpect(status().isNotFound());
        mvc.perform(auth(post(ROOT + repo + "/java-upgrade"), bearer(owner))).andExpect(status().isOk())
                .andExpect(content().json("[]"));
        assertEquals(2L, db.queryForObject("select count(*) from repository_files where id in (?,?)",
                Long.class, file, prohibited));
        verify(embeddings, never()).generateEmbeddings(anyList());
        verifyNoInteractions(textProvider);
    }

    @Test
    void rejectsUnsafeUserTextAndWithholdsGeneratedCredentialsWithoutEchoing() throws Exception {
        var owner = account();
        UUID repo = repository(owner);
        seed(repo, OWNED, false);
        String synthetic = "nonfunctional-user-fixture";
        mvc.perform(auth(post(ROOT + repo + "/search").param("type", "semantic")
                        .param("query", "password=\"" + synthetic + "\""), bearer(owner)))
                .andExpect(status().isBadRequest()).andExpect(content().string(not(containsString(synthetic))));
        mvc.perform(chat(repo, bearer(owner)).content("{\"question\":\"password=" + synthetic + "\"}"))
                .andExpect(status().isBadRequest()).andExpect(content().string(not(containsString(synthetic))));
        verifyNoInteractions(embeddings, textProvider);

        when(embeddings.generateEmbedding(QUERY)).thenReturn(vector(false));
        when(textProvider.generateText(anyString())).thenReturn("password=\"" + synthetic + "\"");
        mvc.perform(chat(repo, bearer(owner))).andExpect(status().isOk())
                .andExpect(jsonPath("$.answer").value("The generated answer was withheld by the sensitive content policy."))
                .andExpect(jsonPath("$.sources.length()").value(0))
                .andExpect(content().string(not(containsString(synthetic))));
    }

    @Test
    void rejectsUnsafeNeighborBeforePromptEvenWhenWholeFileIsSafe() throws Exception {
        var owner = account();
        UUID repo = repository(owner);
        UUID file = seed(repo, OWNED, false);
        db.update("""
                insert into code_chunks(repository_file_id,chunk_index,start_line,end_line,content)
                values (?,1,2,2,?)
                """, file, "password=\"nonfunctional-neighbor-value\"");
        when(embeddings.generateEmbedding(QUERY)).thenReturn(vector(false));
        when(textProvider.generateText(anyString())).thenReturn("Answer [S1]");
        mvc.perform(chat(repo, bearer(owner))).andExpect(status().isOk())
                .andExpect(jsonPath("$.sources.length()").value(1));
        var prompt = ArgumentCaptor.forClass(String.class);
        verify(textProvider).generateText(prompt.capture());
        assertTrue(prompt.getValue().contains(OWNED));
        assertFalse(prompt.getValue().contains("nonfunctional-neighbor-value"));
    }

    private MockHttpServletRequestBuilder search(UUID repo, String mode, String token) {
        return auth(post(ROOT + repo + "/search").param("query", QUERY).param("type", mode).param("limit", "1"), token);
    }

    private MockHttpServletRequestBuilder chat(UUID repo, String token) {
        return auth(post(ROOT + repo + "/chat").contentType(MediaType.APPLICATION_JSON)
                .content("{\"question\":\"needle\"}"), token);
    }

    private MockHttpServletRequestBuilder auth(MockHttpServletRequestBuilder request, String token) {
        return token == null ? request : request.header(HttpHeaders.AUTHORIZATION, token);
    }

    private AuthenticatedUser account() {
        String email = UUID.randomUUID() + "@example.com";
        var id = db.queryForObject("insert into users(email,password_hash,display_name) values (?,'fixture-hash','Fixture') returning id",
                UUID.class, email);
        return new AuthenticatedUser(id, email, Role.USER);
    }

    private String bearer(AuthenticatedUser identity) {
        return "Bearer " + tokens.issue(identity).accessToken();
    }

    @Test
    void aChunkIdCannotApproveAStaleFragmentAgainstChangedWholeSource() {
        UUID repo = repository(account());
        UUID file = seed(repo, OWNED, false);
        db.update("update repository_files set content=? where id=?",
                OWNED + "\n-----BEGIN PRIVATE KEY-----\nnonfunctional\n", file);
        var before = keyword.search(repo, QUERY, 1);
        assertEquals(1, before.size());
        assertTrue(evidence.filter(repo, before).isEmpty());

        String replacement = "class Replacement { String name = \"needle\"; }";
        db.update("update repository_files set content=? where id=?", replacement, file);
        db.update("update code_chunks set content=? where id=?", replacement, before.getFirst().chunkId());
        assertTrue(evidence.filter(repo, before).isEmpty());
        var current = keyword.search(repo, QUERY, 1);
        assertEquals(before.getFirst().chunkId(), current.getFirst().chunkId());
        assertEquals(current, evidence.filter(repo, current));
    }

    private UUID repository(AuthenticatedUser owner) {
        UUID id = UUID.randomUUID();
        db.update("""
                insert into repositories(id,github_id,owner,name,full_name,default_branch,owner_user_id)
                values (?,?,'fixture',?,?,'main',?)
                """, id, id.getLeastSignificantBits(), id.toString(), "fixture/" + id, owner == null ? null : owner.id());
        return id;
    }

    private UUID seed(UUID repo, String source, boolean stronger) {
        return seed(repo, source, stronger, "Same.java");
    }

    private UUID seed(UUID repo, String source, boolean stronger, String path) {
        UUID file = seedSearchFile(repo, path);
        db.update("update repository_files set content=? where id=?", source, file);
        db.update("update code_chunks set content=?, symbol_name=? where repository_file_id=?",
                source, stronger ? QUERY : null, file);
        db.update("""
                update embeddings set embedding=?::vector where code_chunk_id in
                (select id from code_chunks where repository_file_id=?)
                """, Arrays.toString(vector(!stronger)), file);
        return file;
    }

    private float[] vector(boolean weaker) {
        var vector = new float[1536];
        vector[0] = 1;
        if (weaker) vector[1] = 1;
        return vector;
    }

    private GitHubRepositoryResponse upstream(long githubId, String name, boolean privateRepo) {
        return new GitHubRepositoryResponse(githubId, name, "fixture/" + name, null, null, "main",
                privateRepo, new GitHubRepositoryResponse.Owner("fixture"));
    }
}
