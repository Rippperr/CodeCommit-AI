
package com.codecommitai.codechunk.service;

import com.codecommitai.codechunk.entity.CodeChunk;
import com.codecommitai.codechunk.parser.CodeUnitProcessingService;
import com.codecommitai.codechunk.parser.JavaSourceParser;
import com.codecommitai.codechunk.repository.CodeChunkRepository;
import com.codecommitai.repositoryfile.entity.RepositoryFile;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.annotation.Propagation;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Service
public class CodeChunkService {

    private static final Logger log = LoggerFactory.getLogger(CodeChunkService.class);
    private static final int CHUNK_SIZE = 100;
    private static final int CHUNK_OVERLAP = 10;

    private final CodeChunkRepository codeChunkRepository;
    private final CodeUnitProcessingService codeUnitProcessingService;

    public CodeChunkService(
            CodeChunkRepository codeChunkRepository,
            CodeUnitProcessingService codeUnitProcessingService
    ) {
        this.codeChunkRepository = codeChunkRepository;
        this.codeUnitProcessingService = codeUnitProcessingService;
    }

    public List<CodeChunk> prepare(RepositoryFile repositoryFile) {
        if (repositoryFile.getContent() == null
                || repositoryFile.getContent().isBlank()) {

            throw new IllegalStateException(
                    "Repository file has no content: " + repositoryFile.getPath()
            );
        }

        List<CodeChunk> chunks = createReplacementChunks(repositoryFile);
        if (chunks.isEmpty()) {
            throw new IllegalStateException("No replacement chunks for file: " + repositoryFile.getId());
        }

        return chunks;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    void replace(RepositoryFile file, List<CodeChunk> chunks) {
        codeChunkRepository.deleteAllByRepositoryFileId(file.getId());

        // Execute DELETE before inserting chunks with index 0.
        codeChunkRepository.flush();

        codeChunkRepository.saveAll(chunks);
        codeChunkRepository.flush();
    }

    private List<CodeChunk> createReplacementChunks(RepositoryFile repositoryFile) {
        if (isJavaFile(repositoryFile)) {
            try {
                List<CodeChunk> chunks = createSyntaxAwareChunks(repositoryFile);
                if (!chunks.isEmpty()) {
                    return chunks;
                }
                log.debug("Using fixed-size chunks for file {}: no usable Java units",
                        repositoryFile.getId());
            } catch (JavaSourceParser.JavaSourceParsingException exception) {
                log.warn("Using fixed-size chunks for file {}: Java parsing failed",
                        repositoryFile.getId());
            }
        }
        return createFixedSizeChunks(repositoryFile);
    }

    public boolean isJavaFile(RepositoryFile repositoryFile) {

        String extension = repositoryFile.getExtension();

        if (extension != null
                && extension.trim().replaceFirst("^\\.", "")
                        .equalsIgnoreCase("java")) {
            return true;
        }

        String path = repositoryFile.getPath();

        if (path != null && path.toLowerCase().endsWith(".java")) {
            return true;
        }

        String fileName = repositoryFile.getFileName();

        return fileName != null
                && fileName.toLowerCase().endsWith(".java");
    }

    private List<CodeChunk> createSyntaxAwareChunks(
            RepositoryFile repositoryFile
    ) {

        List<JavaSourceParser.ParsedCodeUnit> codeUnits =
                codeUnitProcessingService.process(
                        repositoryFile.getContent()
                );

        List<CodeChunk> chunks = new ArrayList<>();

        int chunkIndex = 0;

        for (JavaSourceParser.ParsedCodeUnit codeUnit : codeUnits) {

            if (codeUnit == null || codeUnit.content() == null || codeUnit.content().isBlank()) {
                continue;
            }

            CodeChunk chunk = new CodeChunk();

            chunk.setRepositoryFile(repositoryFile);
            chunk.setChunkIndex(chunkIndex++);
            chunk.setContent(codeUnit.content());
            chunk.setStartLine(codeUnit.startLine());
            chunk.setEndLine(codeUnit.endLine());
            chunk.setTokenCount(
                    estimateTokenCount(codeUnit.content())
            );

            // Persist syntax-aware metadata.
            chunk.setChunkType(codeUnit.chunkType());
            chunk.setSymbolName(codeUnit.symbolName());
            chunk.setParentSymbol(codeUnit.parentSymbol());
            chunk.setQualifiedName(codeUnit.qualifiedName());
            chunk.setSegmentIndex(codeUnit.segmentIndex());

            chunks.add(chunk);
        }

        return chunks;
    }

    private List<CodeChunk> createFixedSizeChunks(
            RepositoryFile repositoryFile
    ) {

        List<String> lines =
                repositoryFile.getContent().lines().toList();

        if (lines.isEmpty()) {
            return List.of();
        }

        List<CodeChunk> chunks = new ArrayList<>();

        int chunkIndex = 0;
        int startLine = 0;

        while (startLine < lines.size()) {

            int endLine = Math.min(
                    startLine + CHUNK_SIZE,
                    lines.size()
            );

            List<String> chunkLines =
                    lines.subList(startLine, endLine);

            String chunkContent = String.join(
                    System.lineSeparator(),
                    chunkLines
            );

            CodeChunk codeChunk = new CodeChunk();

            codeChunk.setRepositoryFile(repositoryFile);
            codeChunk.setChunkIndex(chunkIndex);
            codeChunk.setContent(chunkContent);
            codeChunk.setStartLine(startLine + 1);
            codeChunk.setEndLine(endLine);
            codeChunk.setTokenCount(
                    estimateTokenCount(chunkContent)
            );

            // Ordinary chunks have no syntax metadata.
            codeChunk.setSegmentIndex(0);

            if (!chunkContent.isBlank()) {
                chunks.add(codeChunk);
                chunkIndex++;
            }

            if (endLine >= lines.size()) {
                break;
            }

            startLine = endLine - CHUNK_OVERLAP;

            if (startLine < 0) {
                startLine = 0;
            }
        }

        return chunks;
    }

    @Transactional(readOnly = true)
    public List<CodeChunk> getChunksForFile(UUID repositoryFileId) {

        return codeChunkRepository
                .findAllByRepositoryFileIdOrderByChunkIndex(repositoryFileId);
    }

    @Transactional(readOnly = true)
    public List<CodeChunk> getChunksForRepository(UUID repositoryId) {

        return codeChunkRepository
                .findAllByRepositoryFileRepositoryId(repositoryId);
    }

    private int estimateTokenCount(String content) {

        if (content == null || content.isBlank()) {
            return 0;
        }

        return content.trim().split("\\s+").length;
    }
}
