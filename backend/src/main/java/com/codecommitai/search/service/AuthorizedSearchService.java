package com.codecommitai.search.service;

import com.codecommitai.exception.InvalidRequestException;
import com.codecommitai.repository.service.PublicRepositoryAccess;
import com.codecommitai.repository.dto.RepositoryEvidence;
import com.codecommitai.security.source.SensitiveSourcePolicy;
import com.codecommitai.security.source.StoredEvidencePolicy;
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
    private final StoredEvidencePolicy evidence;

    public AuthorizedSearchService(PublicRepositoryAccess access, KeywordSearchService keyword,
                                   SemanticSearchService semantic, HybridSearchService hybrid, StoredEvidencePolicy evidence) {
        this.access = access;
        this.keyword = keyword;
        this.semantic = semantic;
        this.hybrid = hybrid;
        this.evidence = evidence;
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
        SensitiveSourcePolicy.requireUserText(query);
        return switch (mode) {
            case "keyword" -> evidence.filter(repositoryId, keyword.search(repositoryId, query, limit));
            case "semantic" -> evidence.filter(repositoryId, semantic.search(repositoryId, query, limit));
            case "hybrid" -> evidence.filter(repositoryId, hybrid.search(repositoryId, query, limit));
            default -> throw new IllegalStateException("Unrecognized search mode");
        };
    }
}
