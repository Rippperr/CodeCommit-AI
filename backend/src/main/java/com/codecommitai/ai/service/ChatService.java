
package com.codecommitai.ai.service;

import com.codecommitai.ai.dto.ChatRequest;
import com.codecommitai.ai.dto.ChatResponse;
import com.codecommitai.ai.dto.SourceReference;
import com.codecommitai.ai.provider.TextGenerationProvider;
import com.codecommitai.search.dto.SearchResult;
import com.codecommitai.search.service.HybridSearchService;
import com.codecommitai.search.service.RelatedChunkService;
import static com.codecommitai.search.service.KeywordSearchService.MAX_QUERY_LENGTH;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

@Service
public class ChatService {

    private static final int SEARCH_LIMIT = 10;

    // The prompt reserves bracketed numeric S-IDs. Reject malformed lists and noncanonical variants too.
    private static final Pattern SOURCE_CITATION =
            Pattern.compile("\\[(\\s*[Ss](?=[\\d\\s+#?\\-\\]])[^\\[\\]\\r\\n]*)\\]");

    private final HybridSearchService hybridSearchService;
    private final RelatedChunkService relatedChunkService;
    private final CodebasePromptBuilder promptBuilder;
    private final TextGenerationProvider textGenerationProvider;

    public ChatService(
            HybridSearchService hybridSearchService,
            RelatedChunkService relatedChunkService,
            CodebasePromptBuilder promptBuilder,
            TextGenerationProvider textGenerationProvider
    ) {
        this.hybridSearchService = hybridSearchService;
        this.relatedChunkService = relatedChunkService;
        this.promptBuilder = promptBuilder;
        this.textGenerationProvider = textGenerationProvider;
    }

    public ChatResponse chat(
            UUID repositoryId,
            String question
    ) {
        if (repositoryId == null) {
            throw new IllegalArgumentException(
                    "Repository ID cannot be null"
            );
        }

        if (question == null || question.isBlank()) {
            throw new IllegalArgumentException(
                    "Question cannot be null or blank"
            );
        }

        if (question.length() > ChatRequest.MAX_QUESTION_LENGTH) {
            throw new IllegalArgumentException("Question must not exceed 4000 characters");
        }
        String normalizedQuestion = question.trim();

        int end = Math.min(normalizedQuestion.length(), MAX_QUERY_LENGTH);
        if (end < normalizedQuestion.length() && Character.isHighSurrogate(normalizedQuestion.charAt(end - 1))) {
            end--;
        }
        String retrievalQuery = normalizedQuestion.substring(0, end);
        List<SearchResult> searchResults =
                hybridSearchService.search(
                        repositoryId,
                        retrievalQuery,
                        SEARCH_LIMIT
                );

        System.out.printf(
                "[CHAT DIAGNOSTICS] Hybrid search returned %d chunks.%n",
                searchResults == null ? 0 : searchResults.size()
        );

        List<SearchResult> expandedResults =
                relatedChunkService.expand(
                        repositoryId,
                        searchResults
                );

        System.out.printf(
                "[CHAT DIAGNOSTICS] Related chunk expansion returned %d chunks.%n",
                expandedResults == null ? 0 : expandedResults.size()
        );

        PromptBuildResult promptBuildResult =
                promptBuilder.buildPrompt(
                        normalizedQuestion,
                        expandedResults
                );

        System.out.printf(
                "[CHAT DIAGNOSTICS] Prompt builder included %d sources.%n",
                promptBuildResult.sources().size()
        );

        if (promptBuildResult.sources().isEmpty()) {
            return new ChatResponse("Insufficient repository evidence to answer this question.", List.of());
        }

        String answer =
                textGenerationProvider.generateText(
                        promptBuildResult.prompt()
                );

        return new ChatResponse(
                validateCitations(answer, promptBuildResult.sources()),
                promptBuildResult.sources()
        );
    }
    private String validateCitations(String answer, List<SourceReference> sources) {
        Set<String> suppliedIds = sources.stream().map(SourceReference::sourceId).collect(Collectors.toSet());
        return SOURCE_CITATION.matcher(answer).replaceAll(match ->
                suppliedIds.contains(match.group(1)) ? match.group() : "(unverified source)");
    }
}
