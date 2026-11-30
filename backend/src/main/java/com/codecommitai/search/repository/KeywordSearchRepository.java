
package com.codecommitai.search.repository;

import com.codecommitai.codechunk.entity.CodeChunk;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.UUID;

public interface KeywordSearchRepository
        extends JpaRepository<CodeChunk, UUID> {

    @Query(value = """
            WITH query_tokens AS MATERIALIZED (
                SELECT DISTINCT token,
                    '%' || replace(replace(replace(token, '!', '!!'), '%', '!%'), '_', '!_') || '%' AS pattern
                FROM regexp_split_to_table(
                    LOWER(:query),
                    '[^a-z0-9_]+'
                ) AS token
                WHERE LENGTH(token) > 0
                  AND token NOT IN (
                      'a', 'an', 'and', 'are', 'as', 'at',
                      'be', 'been', 'being', 'but', 'by',
                      'can', 'could', 'describe', 'do', 'does',
                      'for', 'from', 'how', 'in', 'into', 'is',
                      'it', 'its', 'of', 'on', 'or', 'that',
                      'the', 'their', 'them', 'then', 'there',
                      'these', 'this', 'those', 'to', 'was',
                      'were', 'what', 'when', 'where', 'which',
                      'who', 'why', 'will', 'with', 'would',
                      'work', 'works', 'working', 'exactly',
                      'actually', 'please', 'explain', 'repository'
                  )
            ),
            identifier AS (
                SELECT CASE WHEN strpos(:query, '(') > 0
                    THEN replace(regexp_replace(trim(:query), '[[:space:]]+', '', 'g'), '...', '[]')
                    ELSE trim(:query) END AS name
            ),
            lookup AS (
                SELECT name, split_part(name, '(', 1) AS member,
                       substr(name, length(split_part(name, '(', 1)) + 1) AS parameters
                FROM identifier
            ),
            candidates AS (
                SELECT rf.path AS filePath, rf.file_name AS fileName, c.chunk_index AS chunkIndex,
                       c.start_line AS startLine, c.end_line AS endLine, c.content,
                       coalesce(c.symbol_name = q.name OR (
                           (decl.member = q.member OR right(decl.member, length(q.member) + 1) = '.' || q.member)
                           AND (q.parameters = '' OR q.parameters = regexp_replace(
                               substr(c.qualified_name, length(decl.member) + 1), '[[:space:]]+', '', 'g'))
                       ), false) AS exactSymbolMatch,
                       lexical.relevance, rf.repository_id AS repositoryId, c.id AS chunkId
                FROM repository_files rf
                JOIN code_chunks c ON c.repository_file_id = rf.id
                CROSS JOIN lookup q
                CROSS JOIN LATERAL (SELECT split_part(c.qualified_name, '(', 1) AS member) decl
                CROSS JOIN LATERAL (
                    SELECT coalesce(avg(CASE
                        WHEN lower(c.symbol_name) = qt.token THEN 3.0
                        WHEN lower(rf.file_name) LIKE qt.pattern ESCAPE '!' THEN 3.0
                        WHEN lower(rf.path) LIKE qt.pattern ESCAPE '!' THEN 2.0
                        WHEN lower(c.qualified_name) LIKE qt.pattern ESCAPE '!' THEN 2.0
                        WHEN lower(c.content) LIKE qt.pattern ESCAPE '!' THEN 1.0
                        ELSE 0.0 END) / 3.0, 0.0) AS relevance
                    FROM query_tokens qt
                ) lexical
                WHERE rf.repository_id = :repositoryId
            )
            SELECT filePath, fileName, chunkIndex, startLine, endLine, content, exactSymbolMatch, repositoryId, chunkId,
                   CAST(CASE WHEN exactSymbolMatch THEN 1.0 ELSE relevance END AS double precision) AS relevanceScore
            FROM candidates
            WHERE exactSymbolMatch OR relevance > 0
            ORDER BY exactSymbolMatch DESC, relevanceScore DESC, filePath, chunkIndex
            LIMIT :limit
            """,
            nativeQuery = true)
    List<KeywordSearchProjection> search(
            @Param("repositoryId") UUID repositoryId,
            @Param("query") String query,
            @Param("limit") int limit
    );
}
