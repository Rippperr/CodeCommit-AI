
package com.codecommitai.ai.service;

import com.codecommitai.ai.dto.ChatRequest;
import com.codecommitai.ai.dto.ChatResponse;
import com.codecommitai.ai.dto.SourceReference;
import com.codecommitai.ai.provider.TextGenerationProvider;
import com.codecommitai.repository.service.PublicRepositoryAccess;
import com.codecommitai.repository.dto.RepositoryEvidence;
import com.codecommitai.search.dto.SearchResult;
import com.codecommitai.search.service.HybridSearchService;
import com.codecommitai.search.service.RelatedChunkService;
import com.codecommitai.security.source.SensitiveSourcePolicy;
import com.codecommitai.security.source.StoredEvidencePolicy;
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
    private final PublicRepositoryAccess access;
    private final RelatedChunkService relatedChunkService;
    private final CodebasePromptBuilder promptBuilder;
    private final TextGenerationProvider textGenerationProvider;
    private final StoredEvidencePolicy evidence;

    public ChatService(
            PublicRepositoryAccess access,
            HybridSearchService hybridSearchService,
            RelatedChunkService relatedChunkService,
            CodebasePromptBuilder promptBuilder,
            TextGenerationProvider textGenerationProvider, StoredEvidencePolicy evidence
    ) {
        this.access = access;
        this.hybridSearchService = hybridSearchService;
        this.relatedChunkService = relatedChunkService;
        this.promptBuilder = promptBuilder;
        this.textGenerationProvider = textGenerationProvider;
        this.evidence = evidence;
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
        access.require(repositoryId);
        SensitiveSourcePolicy.requireUserText(question);
        List<SearchResult> searchResults = RepositoryEvidence.requireScope(repositoryId,
                hybridSearchService.search(repositoryId, retrievalQuery, SEARCH_LIMIT));
        List<SearchResult> expandedResults = RepositoryEvidence.requireScope(repositoryId,
                relatedChunkService.expand(repositoryId, evidence.filter(repositoryId, searchResults)));
        expandedResults = evidence.filter(repositoryId, expandedResults);
        PromptBuildResult promptBuildResult = promptBuilder.buildPrompt(normalizedQuestion, expandedResults);

        if (promptBuildResult.sources().isEmpty()) {
            return new ChatResponse("Insufficient repository evidence to answer this question.", List.of());
        }

        SensitiveSourcePolicy.requireProviderText(promptBuildResult.prompt());
        String answer =
                textGenerationProvider.generateText(
                        promptBuildResult.prompt()
                );
        if (!SensitiveSourcePolicy.safeText(answer)) {
            return new ChatResponse("The generated answer was withheld by the sensitive content policy.", List.of());
        }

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
