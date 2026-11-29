package com.codecommitai.repositoryfile.controller;

import com.codecommitai.indexing.service.IndexingService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.UUID;

import static org.hamcrest.Matchers.containsString;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(RepositoryFileContentController.class)
@AutoConfigureMockMvc(addFilters = false)
class LegacyDownloadHttpTest {
    @Autowired MockMvc http;
    @MockitoBean IndexingService indexing;

    @Test void retiredDownloadReturnsGoneWithoutStartingWork() throws Exception {
        http.perform(post("/api/v1/repositories/{id}/files/download", UUID.randomUUID()))
                .andExpect(status().isGone())
                .andExpect(jsonPath("$.detail", containsString("Download-only")))
                .andExpect(header().doesNotExist("Location"));
        verifyNoInteractions(indexing);
    }
}
