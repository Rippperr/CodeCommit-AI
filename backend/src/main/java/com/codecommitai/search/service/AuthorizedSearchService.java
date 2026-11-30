package com.codecommitai.search.service;

import com.codecommitai.exception.InvalidRequestException;
import com.codecommitai.repository.service.PublicRepositoryAccess;
import com.codecommitai.repository.dto.RepositoryEvidence;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Locale;
import java.util.UUID;

@Service
public class AuthorizedSearchService {
    private final PublicRepositoryAccess access;
    private final KeywordSearchService keyword;
    private final SemanticSearchService semantic;
    private final HybridSearchService hybrid;

    public AuthorizedSearchService(PublicRepositoryAccess access, KeywordSearchService keyword,
                                   SemanticSearchService semantic, HybridSearchService hybrid) {
        this.access = access;
        this.keyword = keyword;
        this.semantic = semantic;
        this.hybrid = hybrid;
    }

    public List<? extends RepositoryEvidence> search(UUID repositoryId, String query, String type, int limit) {
        if (repositoryId == null || query == null || query.isBlank()
                || query.trim().length() > KeywordSearchService.MAX_QUERY_LENGTH || limit < 1 || limit > 50) {
            throw new InvalidRequestException("Invalid search query or limit");
        }
        String mode = type == null ? "" : type.toLowerCase(Locale.ROOT);
        if (!List.of("keyword", "semantic", "hybrid").contains(mode)) {
            throw new InvalidRequestException("Unsupported search type");
        }
        access.require(repositoryId);
        return switch (mode) {
            case "keyword" -> RepositoryEvidence.requireScope(repositoryId, keyword.search(repositoryId, query, limit));
            case "semantic" -> RepositoryEvidence.requireScope(repositoryId, semantic.search(repositoryId, query, limit));
            case "hybrid" -> RepositoryEvidence.requireScope(repositoryId, hybrid.search(repositoryId, query, limit));
            default -> throw new IllegalStateException("Unrecognized search mode");
        };
    }
}
