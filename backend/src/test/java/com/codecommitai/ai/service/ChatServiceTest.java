
package com.codecommitai.ai.service;

import com.codecommitai.ai.dto.ChatResponse;
import com.codecommitai.ai.dto.SourceReference;
import com.codecommitai.ai.provider.TextGenerationProvider;
import com.codecommitai.exception.ResourceNotFoundException;
import com.codecommitai.search.dto.SearchResult;
import com.codecommitai.repository.service.PublicRepositoryAccess;
import com.codecommitai.security.source.StoredEvidencePolicy;
import com.codecommitai.search.service.HybridSearchService;
import com.codecommitai.search.service.RelatedChunkService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ChatServiceTest {

    @Mock
    private HybridSearchService hybridSearchService;

    @Mock
    private RelatedChunkService relatedChunkService;

    @Mock
    private CodebasePromptBuilder promptBuilder;

    @Mock
    private TextGenerationProvider textGenerationProvider;

    @Mock
    private PublicRepositoryAccess access;

    @Mock
    private StoredEvidencePolicy evidence;

    private ChatService chatService;

    @BeforeEach
    void setUp() {
        lenient().when(evidence.filter(any(), anyList())).thenAnswer(call -> call.getArgument(1));
        chatService = new ChatService(access,
                hybridSearchService,
                relatedChunkService,
                promptBuilder,
                textGenerationProvider, evidence
        );
    }

    @ParameterizedTest
    @ValueSource(ints = {499, 500, 501, 4000})
    void boundsOnlyRetrieval(int length) {
        String question = "a".repeat(length);
        var repo = UUID.randomUUID();
        when(promptBuilder.buildPrompt(eq(question), anyList())).thenReturn(
                new PromptBuildResult(question, List.of(new SourceReference("A", 1, 1, "S1"))));
        when(textGenerationProvider.generateText(question)).thenReturn("answer [S1]");
        chatService.chat(repo, question);
        verify(hybridSearchService).search(repo, question.substring(0, Math.min(500, length)), 10);
        verify(textGenerationProvider).generateText(question);
    }

    @Test
    void retrievalPrefixKeepsSupplementaryCharactersIntact() {
        UUID repo = UUID.randomUUID();
        String prefix = "x".repeat(499);
        String question = prefix + Character.toString(0x1F600) + "?";
        when(promptBuilder.buildPrompt(eq(question), anyList())).thenReturn(new PromptBuildResult(question, List.of()));
        chatService.chat(repo, question);
        verify(hybridSearchService).search(repo, prefix, 10);
    }

    @Test
    void chat_shouldRetrieveRelatedChunksGenerateAnswerAndReturnSources() {

        UUID repositoryId = UUID.randomUUID();

        String question = "Explain indexing";

        String prompt = "Prepared RAG prompt";

        String answer =
                "Indexing processes repository files into searchable chunks.";

        SearchResult searchResult = new SearchResult(
                "src/main/java/IndexingService.java",
                "IndexingService.java",
                0,
                10,
                25,
                "public class IndexingService {}",
                0.95,
                0.90,
                0.85, false, false, repositoryId
        );

        SearchResult relatedResult = new SearchResult(
                "src/main/java/IndexingService.java",
                "IndexingService.java",
                1,
                26,
                40,
                "private void processFiles() {}",
                0.0,
                null,
                null, false, false, repositoryId
        );

        List<SearchResult> searchResults =
                List.of(searchResult);

        List<SearchResult> expandedResults =
                List.of(searchResult, relatedResult);

        List<SourceReference> sources =
                List.of(
                        new SourceReference(
                                "src/main/java/IndexingService.java",
                                10,
                                25
                        )
                );

        PromptBuildResult promptBuildResult =
                new PromptBuildResult(prompt, sources);

        when(hybridSearchService.search(
                repositoryId,
                question,
                10
        )).thenReturn(searchResults);

        when(relatedChunkService.expand(
                repositoryId,
                searchResults
        )).thenReturn(expandedResults);

        when(promptBuilder.buildPrompt(
                question,
                expandedResults
        )).thenReturn(promptBuildResult);

        when(textGenerationProvider.generateText(prompt))
                .thenReturn(answer);

        ChatResponse response =
                chatService.chat(
                        repositoryId,
                        question
                );

        assertEquals(answer, response.answer());

        assertEquals(1, response.sources().size());

        assertEquals(
                "src/main/java/IndexingService.java",
                response.sources().get(0).filePath()
        );

        assertEquals(
                10,
                response.sources().get(0).startLine()
        );

        assertEquals(
                25,
                response.sources().get(0).endLine()
        );

        verify(hybridSearchService).search(
                repositoryId,
                question,
                10
        );

        verify(relatedChunkService).expand(
                repositoryId,
                searchResults
        );

        verify(promptBuilder).buildPrompt(
                question,
                expandedResults
        );

        verify(textGenerationProvider).generateText(prompt);
    }

    @Test
    void chat_shouldReturnEmptySourcesWhenNoCodeIsFound() {

        UUID repositoryId = UUID.randomUUID();

        String question = "Explain an unknown feature";

        String prompt = "Prompt with no retrieved code";

        String answer =
                "Insufficient repository evidence to answer this question.";

        PromptBuildResult promptBuildResult =
                new PromptBuildResult(prompt, List.of());

        when(hybridSearchService.search(
                repositoryId,
                question,
                10
        )).thenReturn(List.of());

        when(relatedChunkService.expand(
                repositoryId,
                List.of()
        )).thenReturn(List.of());

        when(promptBuilder.buildPrompt(
                question,
                List.of()
        )).thenReturn(promptBuildResult);

        ChatResponse response =
                chatService.chat(
                        repositoryId,
                        question
                );

        assertEquals(answer, response.answer());

        assertTrue(response.sources().isEmpty());

        verify(hybridSearchService).search(
                repositoryId,
                question,
                10
        );

        verify(relatedChunkService).expand(
                repositoryId,
                List.of()
        );

        verify(promptBuilder).buildPrompt(
                question,
                List.of()
        );

        verifyNoInteractions(textGenerationProvider);
    }

    @Test
    void chatValidatesGeneratedIdsAgainstTheEvidenceThatSurvivedSelection() {
        UUID repo = UUID.randomUUID();
        var service = new ChatService(access, hybridSearchService, relatedChunkService,
                new CodebasePromptBuilder(), textGenerationProvider, evidence);
        var results = List.of(
                new SearchResult("A.java", "A.java", 0, 1, 1, "example", 1.0, null, null, false, false, repo),
                new SearchResult("B.java", "B.java", 0, 1, 1, "example", 0.9, null, null, false, false, repo));
        when(hybridSearchService.search(repo, "Explain", 10)).thenReturn(results);
        when(relatedChunkService.expand(repo, results)).thenReturn(results);
        when(textGenerationProvider.generateText(anyString()))
                .thenReturn("Shown [S1]. Skipped [S2]. Invented [S999999999999999]. Mixed [S1, S2].");
        var response = service.chat(repo, "Explain");
        assertEquals("Shown [S1]. Skipped (unverified source). Invented (unverified source). Mixed (unverified source).",
                response.answer());
        assertEquals(List.of(new SourceReference("A.java", 1, 1, "S1")), response.sources());
    }

    @Test
    void chatSkipsGenerationWhenAllRetrievedEvidenceIsUnusable() {
        UUID repo = UUID.randomUUID();
        var service = new ChatService(access, hybridSearchService, relatedChunkService,
                new CodebasePromptBuilder(), textGenerationProvider, evidence);
        var results = List.of(new SearchResult("A.java", "A.java", 0, 1, 1,
                "x".repeat(8001), 1.0, null, null, false, false, repo));
        when(hybridSearchService.search(repo, "Explain", 10)).thenReturn(results);
        when(relatedChunkService.expand(repo, results)).thenReturn(results);
        var response = service.chat(repo, "Explain");
        assertEquals("Insufficient repository evidence to answer this question.", response.answer());
        assertTrue(response.sources().isEmpty());
        verifyNoInteractions(textGenerationProvider);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void rejectsForeignEvidenceBeforePromptAssembly(boolean fromExpansion) {
        UUID repo = UUID.randomUUID();
        var owned = List.of(new SearchResult("A.java", "A.java", 0, 1, 1, "owned", 1.0,
                null, null, false, false, repo));
        var foreign = List.of(new SearchResult("A.java", "A.java", 0, 1, 1, "foreign", 1.0,
                null, null, false, false, UUID.randomUUID()));
        when(hybridSearchService.search(repo, "Explain", 10)).thenReturn(fromExpansion ? owned : foreign);
        if (fromExpansion) {
            when(relatedChunkService.expand(repo, owned)).thenReturn(foreign);
        }
        assertThrows(IllegalStateException.class, () -> chatService.chat(repo, "Explain"));
        if (!fromExpansion) {
            verifyNoInteractions(relatedChunkService);
        }
        verifyNoInteractions(promptBuilder, textGenerationProvider);
    }

    @Test
    void deniedRepositoryDoesNotReachRetrievalPromptingOrGeneration() {
        UUID repo = UUID.randomUUID();
        when(access.require(repo)).thenThrow(new ResourceNotFoundException("Repository not found"));
        assertThrows(ResourceNotFoundException.class, () -> chatService.chat(repo, "Explain"));
        verifyNoInteractions(hybridSearchService, relatedChunkService, promptBuilder, textGenerationProvider);
    }

    @Test
    void chat_shouldRejectNullRepositoryId() {

        assertThrows(
                IllegalArgumentException.class,
                () -> chatService.chat(
                        null,
                        "Explain indexing"
                )
        );

        verifyNoInteractions(
                hybridSearchService,
                relatedChunkService,
                promptBuilder,
                textGenerationProvider
        );
    }

    @Test
    void chat_shouldRejectBlankQuestion() {

        assertThrows(
                IllegalArgumentException.class,
                () -> chatService.chat(
                        UUID.randomUUID(),
                        "   "
                )
        );

        verifyNoInteractions(
                hybridSearchService,
                relatedChunkService,
                promptBuilder,
                textGenerationProvider
        );
    }
}
