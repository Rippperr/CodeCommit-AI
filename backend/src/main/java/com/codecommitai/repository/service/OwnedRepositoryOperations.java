package com.codecommitai.repository.service;

import com.codecommitai.codechunk.service.IndexMaintenance;
import com.codecommitai.embedding.entity.Embedding;
import com.codecommitai.embedding.service.EmbeddingService;
import com.codecommitai.indexing.entity.IndexingJob;
import com.codecommitai.indexing.service.IndexingService;
import com.codecommitai.repositoryfile.entity.RepositoryFile;
import com.codecommitai.repositoryfile.service.RepositoryFileService;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.UUID;

/** User-facing authorization boundary for operations whose internal implementations also serve workers. */
@Service
public class OwnedRepositoryOperations {
    private final RepositoryOwnershipService ownership;
    private final PublicRepositoryAccess publicAccess;
    private final RepositoryFileService files;
    private final IndexMaintenance maintenance;
    private final IndexingService indexing;
    private final EmbeddingService embeddings;

    public OwnedRepositoryOperations(RepositoryOwnershipService ownership, PublicRepositoryAccess publicAccess,
                                     RepositoryFileService files,
                                     IndexMaintenance maintenance, IndexingService indexing, EmbeddingService embeddings) {
        this.ownership = ownership;
        this.publicAccess = publicAccess;
        this.files = files;
        this.maintenance = maintenance;
        this.indexing = indexing;
        this.embeddings = embeddings;
    }

    public List<RepositoryFile> discoverFiles(UUID repositoryId) {
        return files.discoverPublicFiles(ownership.requireOwnedRepository(repositoryId));
    }

    public int chunkRepository(UUID repositoryId) {
        return maintenance.chunkRepository(publicAccess.require(repositoryId).getId());
    }

    public int chunkFile(UUID fileId) {
        var file = ownership.requireOwnedFile(fileId);
        publicAccess.verify(file.getRepository());
        return maintenance.chunkFile(file);
    }

    public List<IndexMaintenance.Preview> upgradeJava(UUID repositoryId, boolean dryRun) {
        return maintenance.upgradeJava(publicAccess.require(repositoryId).getId(), dryRun);
    }

    public IndexingJob startIndexing(UUID repositoryId) {
        return indexing.startIndexing(ownership.requireOwnedRepository(repositoryId).getId());
    }

    public List<IndexingJob> getRepositoryJobs(UUID repositoryId) {
        return indexing.getRepositoryJobs(ownership.requireOwnedRepository(repositoryId).getId());
    }

    public IndexingJob getJob(UUID jobId) {
        return ownership.requireOwnedJob(jobId);
    }

    public IndexingJob executeIndexing(UUID jobId) {
        var job = ownership.requireOwnedJob(jobId);
        return indexing.executePublicIndexing(job.getId(), job.getRepository().getId());
    }

    public int generateForRepository(UUID repositoryId) {
        return embeddings.generateForRepository(publicAccess.require(repositoryId).getId());
    }

    public Embedding generateForChunk(UUID chunkId) {
        var repository = publicAccess.require(ownership.requireOwnedChunkRepositoryId(chunkId));
        return embeddings.generateForChunk(chunkId, repository.getId());
    }
}
