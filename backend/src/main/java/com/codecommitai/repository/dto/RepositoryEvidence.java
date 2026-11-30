package com.codecommitai.repository.dto;

import com.fasterxml.jackson.annotation.JsonIgnore;

import java.util.List;
import java.util.UUID;

/** Internal provenance from the persisted result, excluded from the HTTP DTO contract. */
public interface RepositoryEvidence {
    @JsonIgnore
    UUID repositoryId();

    @JsonIgnore
    UUID chunkId();

    String filePath();
    String fileName();
    String content();

    static <T extends RepositoryEvidence> List<T> requireScope(UUID repositoryId, List<T> results) {
        if (results.stream().anyMatch(result -> result == null || !repositoryId.equals(result.repositoryId()))) {
            throw new IllegalStateException("Retrieved evidence is outside the repository scope");
        }
        return results;
    }
}
