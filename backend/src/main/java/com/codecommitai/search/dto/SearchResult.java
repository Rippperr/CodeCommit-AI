package com.codecommitai.search.dto;

import com.codecommitai.repository.dto.RepositoryEvidence;
import com.fasterxml.jackson.annotation.JsonIgnore;

import java.util.UUID;

public record SearchResult(
        String filePath,
        String fileName,
        Integer chunkIndex,
        Integer startLine,
        Integer endLine,
        String content,
        Double score,
        Double keywordScore,
        Double semanticScore,
        @JsonIgnore boolean exactSymbolMatch,
        @JsonIgnore boolean adjacentCallableSegment,
        @JsonIgnore UUID repositoryId,
        @JsonIgnore UUID chunkId
) implements RepositoryEvidence {
    public SearchResult(String filePath, String fileName, Integer chunkIndex, Integer startLine, Integer endLine,
                        String content, Double score, Double keywordScore, Double semanticScore,
                        boolean exactSymbolMatch, boolean adjacentCallableSegment, UUID repositoryId) {
        this(filePath, fileName, chunkIndex, startLine, endLine, content, score, keywordScore, semanticScore,
                exactSymbolMatch, adjacentCallableSegment, repositoryId, null);
    }
    public SearchResult(String filePath, String fileName, Integer chunkIndex, Integer startLine, Integer endLine,
                        String content, Double score, Double keywordScore, Double semanticScore,
                        boolean exactSymbolMatch, boolean adjacentCallableSegment) {
        this(filePath, fileName, chunkIndex, startLine, endLine, content, score, keywordScore, semanticScore,
                exactSymbolMatch, adjacentCallableSegment, null);
    }

    public SearchResult(String filePath, String fileName, Integer chunkIndex, Integer startLine, Integer endLine,
                        String content, Double score, Double keywordScore, Double semanticScore, boolean exactSymbolMatch) {
        this(filePath, fileName, chunkIndex, startLine, endLine, content, score, keywordScore, semanticScore,
                exactSymbolMatch, false);
    }

    public SearchResult(String filePath, String fileName, Integer chunkIndex, Integer startLine,
                        Integer endLine, String content, Double score, Double keywordScore, Double semanticScore) {
        this(filePath, fileName, chunkIndex, startLine, endLine, content, score, keywordScore, semanticScore, false);
    }
}
