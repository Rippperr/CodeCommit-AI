package com.codecommitai.github.client;

import com.codecommitai.exception.ResourceNotFoundException;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.json.JsonMapper;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.*;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;

class GitHubClientCredentialBoundaryTest {

    @Test
    void publicReadsOmitSharedCredentialsAndTrustedIndexingKeepsThem() {
        String base = "https://fixture.invalid";
        var builder = RestClient.builder();
        var upstream = MockRestServiceServer.bindTo(builder).build();
        var github = new GitHubClient(builder, JsonMapper.builder().build(), base, "synthetic-shared-token");
        String repository = base + "/repos/namespace/project";
        String tree = repository + "/git/trees/main?recursive=1";
        upstream.expect(requestTo(repository)).andExpect(headerDoesNotExist(HttpHeaders.AUTHORIZATION))
                .andRespond(withSuccess("{\"private\":false}", MediaType.APPLICATION_JSON));
        upstream.expect(requestTo(repository + "/contents")).andExpect(headerDoesNotExist(HttpHeaders.AUTHORIZATION))
                .andRespond(withSuccess("[]", MediaType.APPLICATION_JSON));
        upstream.expect(requestTo(tree)).andExpect(headerDoesNotExist(HttpHeaders.AUTHORIZATION))
                .andRespond(withSuccess("{}", MediaType.APPLICATION_JSON));
        upstream.expect(requestTo(repository + "/git/blobs/fixture"))
                .andExpect(headerDoesNotExist(HttpHeaders.AUTHORIZATION))
                .andRespond(withStatus(HttpStatus.NOT_FOUND).body("synthetic upstream detail"));
        upstream.expect(requestTo(tree)).andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer synthetic-shared-token"))
                .andRespond(withSuccess("{}", MediaType.APPLICATION_JSON));
        upstream.expect(requestTo(repository + "/git/blobs/fixture"))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer synthetic-shared-token"))
                .andRespond(withSuccess("{}", MediaType.APPLICATION_JSON));

        github.getRepository("namespace", "project");
        github.getContents("namespace", "project", "");
        github.getPublicRepositoryTree("namespace", "project", "main");
        assertThrows(ResourceNotFoundException.class, () -> github.getPublicBlob("namespace", "project", "fixture"));
        github.getRepositoryTree("namespace", "project", "main");
        github.getBlob("namespace", "project", "fixture");
        upstream.verify();
    }
}
