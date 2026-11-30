package com.codecommitai.embedding.repository;

import com.codecommitai.embedding.dto.VectorSearchResult;
import com.codecommitai.embedding.entity.Embedding;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.UUID;

public interface VectorSearchRepository
        extends JpaRepository<Embedding, UUID> {

    String SEARCH = """
            SELECT f.path, f.file_name, c.chunk_index, c.start_line, c.end_line, c.content,
                   e.embedding <=> CAST(:queryVector AS vector) AS distance, f.repository_id, c.id
            FROM embeddings e
            JOIN code_chunks c ON c.id = e.code_chunk_id
            JOIN repository_files f ON f.id = c.repository_file_id
            WHERE e.model = :model AND e.dimensions = :dimensions AND e.embedding IS NOT NULL
            """;
    String RANK = " ORDER BY distance, f.path, c.chunk_index, f.repository_id LIMIT :limit";

    @Query(value = SEARCH + " AND f.repository_id = :repositoryId" + RANK, nativeQuery = true)
    List<VectorSearchResult> searchByRepository(@Param("repositoryId") UUID repositoryId,
            @Param("queryVector") String queryVector, @Param("model") String model,
            @Param("dimensions") int dimensions, @Param("limit") int limit);

    @Query(value = SEARCH + RANK, nativeQuery = true)
    List<VectorSearchResult> search(@Param("queryVector") String queryVector, @Param("model") String model,
            @Param("dimensions") int dimensions, @Param("limit") int limit);
}
