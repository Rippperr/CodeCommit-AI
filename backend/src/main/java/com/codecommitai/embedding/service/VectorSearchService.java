package com.codecommitai.embedding.service;

import com.codecommitai.embedding.dto.VectorSearchResult;
import com.codecommitai.embedding.entity.Embedding;
import com.codecommitai.embedding.provider.EmbeddingProvider;
import com.codecommitai.embedding.repository.VectorSearchRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

@Service
public class VectorSearchService {

    private static final int MAX_SEARCH_LIMIT = 50;

    private final VectorSearchRepository vectorSearchRepository;
    private final EmbeddingProvider embeddingProvider;

    public VectorSearchService(
            VectorSearchRepository vectorSearchRepository,
            EmbeddingProvider embeddingProvider
    ) {
        this.vectorSearchRepository = vectorSearchRepository;
        this.embeddingProvider = embeddingProvider;
    }

    @Transactional(readOnly = true)
    public List<VectorSearchResult> search(
            float[] queryVector,
            int limit
    ) {

        validateQuery(queryVector, limit);

        return vectorSearchRepository.search(toVectorString(queryVector), embeddingProvider.getModelName(),
                queryVector.length, limit);
    }

    @Transactional(readOnly = true)
    public List<VectorSearchResult> searchByRepository(
            UUID repositoryId,
            float[] queryVector,
            int limit
    ) {

        validateRepositoryId(repositoryId);
        validateQuery(queryVector, limit);

        return vectorSearchRepository.searchByRepository(repositoryId, toVectorString(queryVector),
                embeddingProvider.getModelName(), queryVector.length, limit);
    }

    private void validateRepositoryId(
            UUID repositoryId
    ) {

        if (repositoryId == null) {

            throw new IllegalArgumentException(
                    "Repository ID cannot be null"
            );
        }
    }

    private void validateQuery(
            float[] queryVector,
            int limit
    ) {

        if (queryVector == null ||
                queryVector.length == 0) {

            throw new IllegalArgumentException(
                    "Query vector cannot be null or empty"
            );
        }

        int expectedDimensions =
                embeddingProvider.getDimensions();

        if (expectedDimensions != Embedding.STORAGE_DIMENSIONS) {
            throw new IllegalStateException("Embedding dimensions incompatible with database storage");
        }

        if (queryVector.length != expectedDimensions) {

            throw new IllegalArgumentException(
                    "Query vector must contain exactly "
                            + expectedDimensions
                            + " dimensions"
            );
        }

        if (limit <= 0) {

            throw new IllegalArgumentException(
                    "Limit must be greater than zero"
            );
        }

        if (limit > MAX_SEARCH_LIMIT) {

            throw new IllegalArgumentException(
                    "Limit cannot be greater than "
                            + MAX_SEARCH_LIMIT
            );
        }
    }

    private String toVectorString(
            float[] vector
    ) {

        StringBuilder builder =
                new StringBuilder("[");

        for (int i = 0; i < vector.length; i++) {

            if (i > 0) {
                builder.append(",");
            }

            builder.append(vector[i]);
        }

        builder.append("]");

        return builder.toString();
    }
}
