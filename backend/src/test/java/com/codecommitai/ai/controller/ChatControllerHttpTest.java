
package com.codecommitai.ai.controller;

import com.codecommitai.ai.service.ChatService;
import com.codecommitai.search.controller.SearchController;
import com.codecommitai.repository.service.PublicRepositoryAccess;
import com.codecommitai.search.service.AuthorizedSearchService;
import com.codecommitai.security.source.StoredEvidencePolicy;
import com.codecommitai.search.service.HybridSearchService;
import com.codecommitai.search.service.KeywordSearchService;
import com.codecommitai.search.service.SemanticSearchService;
import java.util.UUID;
import com.codecommitai.exception.GlobalExceptionHandler;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest({ChatController.class, SearchController.class})
@AutoConfigureMockMvc(addFilters = false)
@Import({GlobalExceptionHandler.class, AuthorizedSearchService.class})
class ChatControllerHttpTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private ChatService chatService;

    @MockitoBean KeywordSearchService keyword;
    @MockitoBean SemanticSearchService semantic;
    @MockitoBean HybridSearchService hybrid;
    @MockitoBean PublicRepositoryAccess access;
    @MockitoBean StoredEvidencePolicy evidence;

    @Test
    void rejectsOversizedQuestion() throws Exception {
        mockMvc.perform(post("/api/v1/repositories/{id}/chat", UUID.randomUUID())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"question\":\"" + "x".repeat(4001) + "\"}"))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(chatService);
    }

    @Test
    void rejectsInvalidSearchModeWithoutEchoingIt() throws Exception {
        mockMvc.perform(post("/api/v1/repositories/{id}/search", UUID.randomUUID())
                        .param("query", "example").param("type", "SYNTHETIC_SECRET"))
                .andExpect(status().isBadRequest())
                .andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("SYNTHETIC_SECRET"))));
        verifyNoInteractions(access, keyword, semantic, hybrid);
    }

    @Test
    void providerArgumentFailureIsASanitizedServerError() throws Exception {
        when(chatService.chat(any(), anyString())).thenThrow(new IllegalArgumentException("provider token=SYNTHETIC_SECRET"));
        mockMvc.perform(post("/api/v1/repositories/{id}/chat", UUID.randomUUID())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"question\":\"Explain\"}"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.message").value("Request could not be completed"))
                .andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("SYNTHETIC_SECRET"))));
    }

    @Test
    void chat_shouldRejectBlankQuestion() throws Exception {

        String repositoryId =
                "a2d08518-be93-4ba0-8931-76d50eef3fd3";

        mockMvc.perform(
                post(
                        "/api/v1/repositories/{repositoryId}/chat",
                        repositoryId
                )
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {
                            "question": "   "
                        }
                        """)
        )
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.message")
                .value("Validation failed"))
        .andExpect(jsonPath("$.validationErrors.question")
                .value("Question is required"));

        verifyNoInteractions(chatService);
    }
}
