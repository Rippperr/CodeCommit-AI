package com.codecommitai.embedding.dto;

import com.codecommitai.repository.dto.RepositoryEvidence;
import com.fasterxml.jackson.annotation.JsonIgnore;

import java.util.UUID;

public record VectorSearchResult(
        String filePath,
        String fileName,
        Integer chunkIndex,
        Integer startLine,
        Integer endLine,
        String content,
        Double cosineDistance,
        @JsonIgnore UUID repositoryId,
        @JsonIgnore UUID chunkId
) implements RepositoryEvidence {
    public VectorSearchResult(String filePath, String fileName, Integer chunkIndex, Integer startLine,
                              Integer endLine, String content, Double cosineDistance, UUID repositoryId) {
        this(filePath, fileName, chunkIndex, startLine, endLine, content, cosineDistance, repositoryId, null);
    }
    public VectorSearchResult(String filePath, String fileName, Integer chunkIndex, Integer startLine,
                              Integer endLine, String content, Double cosineDistance) {
        this(filePath, fileName, chunkIndex, startLine, endLine, content, cosineDistance, null);
    }
}
