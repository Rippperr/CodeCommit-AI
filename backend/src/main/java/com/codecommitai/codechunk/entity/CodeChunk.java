
package com.codecommitai.codechunk.entity;

import com.codecommitai.repositoryfile.entity.RepositoryFile;
import jakarta.persistence.*;

import java.time.OffsetDateTime;
import java.util.UUID;

@Entity
@Table(
        name = "code_chunks",
        uniqueConstraints = {
                @UniqueConstraint(
                        name = "uq_code_chunk_index",
                        columnNames = {
                                "repository_file_id",
                                "chunk_index"
                        }
                )
        },
        indexes = {
                @Index(
                        name = "idx_code_chunks_qualified_name",
                        columnList = "qualified_name"
                ),
                @Index(
                        name = "idx_code_chunks_chunk_type",
                        columnList = "chunk_type"
                )
        }
)
public class CodeChunk {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(
            name = "repository_file_id",
            nullable = false,
            foreignKey = @ForeignKey(
                    name = "fk_code_chunks_repository_file"
            )
    )
    private RepositoryFile repositoryFile;

    @Column(
            name = "chunk_index",
            nullable = false
    )
    private Integer chunkIndex;

    @Column(
            name = "content",
            nullable = false,
            columnDefinition = "TEXT"
    )
    private String content;

    @Column(name = "start_line")
    private Integer startLine;

    @Column(name = "end_line")
    private Integer endLine;

    @Column(name = "token_count")
    private Integer tokenCount;

    @Column(name = "chunk_type", length = 50)
    private String chunkType;

    @Column(name = "symbol_name", length = 255)
    private String symbolName;

    @Column(name = "parent_symbol", length = 500)
    private String parentSymbol;

    @Column(name = "qualified_name", length = 1000)
    private String qualifiedName;

    @Column(
            name = "segment_index",
            nullable = false
    )
    private Integer segmentIndex = 0;

    @Column(
            name = "created_at",
            nullable = false
    )
    private OffsetDateTime createdAt;

    @PrePersist
    protected void onCreate() {
        createdAt = OffsetDateTime.now();

        if (segmentIndex == null) {
            segmentIndex = 0;
        }
    }

    public UUID getId() {
        return id;
    }

    public RepositoryFile getRepositoryFile() {
        return repositoryFile;
    }

    public void setRepositoryFile(RepositoryFile repositoryFile) {
        this.repositoryFile = repositoryFile;
    }

    public Integer getChunkIndex() {
        return chunkIndex;
    }

    public void setChunkIndex(Integer chunkIndex) {
        this.chunkIndex = chunkIndex;
    }

    public String getContent() {
        return content;
    }

    public void setContent(String content) {
        this.content = content;
    }

    public Integer getStartLine() {
        return startLine;
    }

    public void setStartLine(Integer startLine) {
        this.startLine = startLine;
    }

    public Integer getEndLine() {
        return endLine;
    }

    public void setEndLine(Integer endLine) {
        this.endLine = endLine;
    }

    public Integer getTokenCount() {
        return tokenCount;
    }

    public void setTokenCount(Integer tokenCount) {
        this.tokenCount = tokenCount;
    }

    public String getChunkType() {
        return chunkType;
    }

    public void setChunkType(String chunkType) {
        this.chunkType = chunkType;
    }

    public String getSymbolName() {
        return symbolName;
    }

    public void setSymbolName(String symbolName) {
        this.symbolName = symbolName;
    }

    public String getParentSymbol() {
        return parentSymbol;
    }

    public void setParentSymbol(String parentSymbol) {
        this.parentSymbol = parentSymbol;
    }

    public String getQualifiedName() {
        return qualifiedName;
    }

    public void setQualifiedName(String qualifiedName) {
        this.qualifiedName = qualifiedName;
    }

    public Integer getSegmentIndex() {
        return segmentIndex;
    }

    public void setSegmentIndex(Integer segmentIndex) {
        this.segmentIndex = segmentIndex;
    }

    public OffsetDateTime getCreatedAt() {
        return createdAt;
    }
}
