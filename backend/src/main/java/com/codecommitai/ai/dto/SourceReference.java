package com.codecommitai.ai.dto;

public record SourceReference(
        String filePath,
        Integer startLine,
        Integer endLine,
        String sourceId
) {
    public SourceReference(String filePath, Integer startLine, Integer endLine) {
        this(filePath, startLine, endLine, null);
    }
}
