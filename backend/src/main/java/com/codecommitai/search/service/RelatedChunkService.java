
package com.codecommitai.search.service;

import com.codecommitai.codechunk.entity.CodeChunk;
import com.codecommitai.codechunk.repository.CodeChunkRepository;
import com.codecommitai.repositoryfile.entity.RepositoryFile;
import com.codecommitai.repositoryfile.repository.RepositoryFileRepository;
import com.codecommitai.search.dto.SearchResult;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
public class RelatedChunkService {

    private final RepositoryFileRepository repositoryFileRepository;
    private final CodeChunkRepository codeChunkRepository;

    public RelatedChunkService(
            RepositoryFileRepository repositoryFileRepository,
            CodeChunkRepository codeChunkRepository
    ) {
        this.repositoryFileRepository = repositoryFileRepository;
        this.codeChunkRepository = codeChunkRepository;
    }

    @Transactional(readOnly = true)
    public List<SearchResult> expand(
            UUID repositoryId,
            List<SearchResult> initialResults
    ) {
        if (repositoryId == null) {
            throw new IllegalArgumentException(
                    "Repository ID cannot be null"
            );
        }

        if (initialResults == null || initialResults.isEmpty()) {
            return List.of();
        }

        Map<String, SearchResult> expandedResults =
                new LinkedHashMap<>();

        // Keep the original search results and their ranking information.
        for (SearchResult result : initialResults) {
            if (result == null || result.filePath() == null
                    || result.chunkIndex() == null) {
                continue;
            }

            expandedResults.putIfAbsent(
                    buildKey(result.filePath(), result.chunkIndex()),
                    result
            );
        }

        for (SearchResult result : List.copyOf(expandedResults.values())) {
            RepositoryFile repositoryFile =
                    repositoryFileRepository
                            .findByRepositoryIdAndPath(
                                    repositoryId,
                                    result.filePath()
                            )
                            .orElse(null);

            if (repositoryFile == null) {
                continue;
            }

            List<CodeChunk> neighboringChunks = codeChunkRepository.findRelatedChunks(
                    repositoryId, repositoryFile.getId(), result.chunkIndex(), result.content());

            for (CodeChunk chunk : neighboringChunks) {
                if (chunk.getRepositoryFile() == null
                        || !repositoryFile.getId().equals(chunk.getRepositoryFile().getId())) {
                    throw new IllegalStateException("Related chunk is outside the source file scope");
                }
                SearchResult neighboringResult =
                        new SearchResult(
                                repositoryFile.getPath(),
                                repositoryFile.getFileName(),
                                chunk.getChunkIndex(),
                                chunk.getStartLine(),
                                chunk.getEndLine(),
                                chunk.getContent(),
                                0.0,
                                null,
                                null,
                                false,
                                "METHOD".equals(chunk.getChunkType()) || "CONSTRUCTOR".equals(chunk.getChunkType()),
                                repositoryId, chunk.getId()
                        );

                expandedResults.putIfAbsent(
                        buildKey(
                                repositoryFile.getPath(),
                                chunk.getChunkIndex()
                        ),
                        neighboringResult
                );
            }
        }

        return List.copyOf(expandedResults.values());
    }

    private String buildKey(
            String filePath,
            Integer chunkIndex
    ) {
        return filePath + "::" + chunkIndex;
    }
}

