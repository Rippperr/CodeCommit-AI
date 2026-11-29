package com.codecommitai.search.dto;

import com.fasterxml.jackson.annotation.JsonIgnore;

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
        @JsonIgnore boolean adjacentCallableSegment
) {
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
