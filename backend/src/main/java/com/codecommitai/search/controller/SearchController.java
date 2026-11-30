package com.codecommitai.search.controller;

import com.codecommitai.search.service.AuthorizedSearchService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/repositories/{repositoryId}/search")
public class SearchController {

    private final AuthorizedSearchService search;

    public SearchController(AuthorizedSearchService search) {
        this.search = search;
    }

    @PostMapping
    public ResponseEntity<?> search(
            @PathVariable UUID repositoryId,
            @RequestParam String query,
            @RequestParam(defaultValue = "keyword") String type,
            @RequestParam(defaultValue = "10") int limit
    ) {

        return ResponseEntity.ok(search.search(repositoryId, query, type, limit));
    }
}
