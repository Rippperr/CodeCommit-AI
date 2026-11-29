
package com.codecommitai.codechunk.repository;

import com.codecommitai.codechunk.entity.CodeChunk;
import org.springframework.data.jpa.repository.JpaRepository;

import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.UUID;

public interface CodeChunkRepository
        extends JpaRepository<CodeChunk, UUID> {

    List<CodeChunk> findAllByRepositoryFileIdOrderByChunkIndex(
            UUID repositoryFileId
    );

    @Query(value = """
            SELECT n.* FROM code_chunks a
            JOIN code_chunks n ON n.repository_file_id = a.repository_file_id AND n.id <> a.id
            WHERE a.repository_file_id = :fileId AND a.chunk_index = :chunkIndex AND a.content = :content
              AND (
                  (a.chunk_type IS NULL AND n.chunk_type IS NULL
                   AND abs(n.chunk_index - a.chunk_index) = 1)
                  OR (a.chunk_type IN ('METHOD', 'CONSTRUCTOR', 'TYPE_CONTEXT')
                      AND (a.chunk_type = 'TYPE_CONTEXT' OR strpos(a.qualified_name, '(') > 0)
                      AND n.chunk_type = a.chunk_type AND n.qualified_name = a.qualified_name
                      AND abs(n.segment_index - a.segment_index) = 1)
                  OR (a.chunk_type IN ('METHOD', 'CONSTRUCTOR', 'TYPE_CONTEXT')
                      AND n.chunk_type = 'TYPE_CONTEXT' AND n.qualified_name = a.parent_symbol
                      AND n.segment_index = 0)
              )
            ORDER BY CASE WHEN n.chunk_type = a.chunk_type AND n.qualified_name = a.qualified_name
                          THEN 0 ELSE 1 END, n.segment_index, n.chunk_index
            """, nativeQuery = true)
    List<CodeChunk> findRelatedChunks(@Param("fileId") UUID fileId, @Param("chunkIndex") int chunkIndex,
                                      @Param("content") String content);

    List<CodeChunk> findAllByRepositoryFileRepositoryId(
            UUID repositoryId
    );

    void deleteAllByRepositoryFileId(
            UUID repositoryFileId
    );
}
