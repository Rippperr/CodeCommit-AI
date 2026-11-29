package com.codecommitai.search.controller;

import com.codecommitai.exception.InvalidRequestException;
import com.codecommitai.embedding.dto.VectorSearchResult;
import com.codecommitai.search.dto.SearchResult;
import com.codecommitai.search.service.HybridSearchService;
import com.codecommitai.search.service.KeywordSearchService;
import com.codecommitai.search.service.SemanticSearchService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/repositories/{repositoryId}/search")
public class SearchController {

    private final KeywordSearchService keywordSearchService;
    private final SemanticSearchService semanticSearchService;
    private final HybridSearchService hybridSearchService;

    public SearchController(
            KeywordSearchService keywordSearchService,
            SemanticSearchService semanticSearchService,
            HybridSearchService hybridSearchService
    ) {
        this.keywordSearchService =
                keywordSearchService;

        this.semanticSearchService =
                semanticSearchService;

        this.hybridSearchService =
                hybridSearchService;
    }

    @PostMapping
    public ResponseEntity<?> search(
            @PathVariable UUID repositoryId,
            @RequestParam String query,
            @RequestParam(defaultValue = "keyword") String type,
            @RequestParam(defaultValue = "10") int limit
    ) {

        if (query == null || query.isBlank() || query.trim().length() > KeywordSearchService.MAX_QUERY_LENGTH
                || limit < 1 || limit > 50) {
            throw new InvalidRequestException("Invalid search query or limit");
        }

        if ("keyword".equalsIgnoreCase(type)) {

            List<SearchResult> results =
                    keywordSearchService.search(
                            repositoryId,
                            query,
                            limit
                    );

            return ResponseEntity.ok(results);
        }

        if ("semantic".equalsIgnoreCase(type)) {

            List<VectorSearchResult> results =
                    semanticSearchService.search(
                            repositoryId,
                            query,
                            limit
                    );

            return ResponseEntity.ok(results);
        }

        if ("hybrid".equalsIgnoreCase(type)) {

            List<SearchResult> results =
                    hybridSearchService.search(
                            repositoryId,
                            query,
                            limit
                    );

            return ResponseEntity.ok(results);
        }

        throw new InvalidRequestException(
                "Unsupported search type"
        );
    }
}
