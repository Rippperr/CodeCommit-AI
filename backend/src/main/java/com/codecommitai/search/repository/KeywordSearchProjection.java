package com.codecommitai.search.repository;

import java.util.UUID;

public interface KeywordSearchProjection {

    String getFilePath();

    String getFileName();

    Integer getChunkIndex();

    Integer getStartLine();

    Integer getEndLine();

    String getContent();

    Double getRelevanceScore();

    boolean getExactSymbolMatch();

    UUID getRepositoryId();
    UUID getChunkId();
}
