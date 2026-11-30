package com.codecommitai.embedding.service;

import com.codecommitai.codechunk.entity.CodeChunk;
import com.codecommitai.codechunk.repository.CodeChunkRepository;
import com.codecommitai.embedding.entity.Embedding;
import com.codecommitai.embedding.provider.EmbeddingProvider;
import com.codecommitai.embedding.repository.EmbeddingRepository;
import com.codecommitai.exception.ResourceNotFoundException;
import com.codecommitai.indexing.service.RepositoryWriter;
import com.codecommitai.repositoryfile.entity.RepositoryFile;
import com.codecommitai.security.source.SensitiveSourcePolicy;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.UUID;

@Service
public class EmbeddingService {
    private final CodeChunkRepository chunks;
    private final EmbeddingRepository embeddings;
    private final EmbeddingProvider provider;
    private final RepositoryWriter writer;
    private final TransactionTemplate tx;
    private final JdbcTemplate db;

    public EmbeddingService(CodeChunkRepository chunks, EmbeddingRepository embeddings, EmbeddingProvider provider,
                            RepositoryWriter writer, TransactionTemplate tx, JdbcTemplate db) {
        this.chunks = chunks;
        this.embeddings = embeddings;
        this.provider = provider;
        this.writer = writer;
        this.tx = tx;
        this.db = db;
    }

    @Transactional(propagation = Propagation.NEVER)
    public List<Embedding> prepare(List<CodeChunk> candidates) {
        var result = new ArrayList<Embedding>();
        if (candidates.isEmpty()) return result;
        var checkedFiles = Collections.newSetFromMap(new IdentityHashMap<RepositoryFile, Boolean>());
        for (var chunk : candidates) {
            var file = chunk.getRepositoryFile();
            if (file == null) throw new ResourceNotFoundException("Source unavailable");
            if (checkedFiles.add(file)) SensitiveSourcePolicy.requireSource(file.getPath(), file.getContent());
            SensitiveSourcePolicy.requireProviderText(chunk.getContent());
        }
        String model = provider.getModelName();
        int dimensions = provider.getDimensions();
        if (model == null || model.isBlank() || model.length() > 255 || dimensions != Embedding.STORAGE_DIMENSIONS)
            throw new IllegalStateException("Embedding model incompatible with storage");
        for (int start = 0; start < candidates.size(); start += 100) {
            var batch = candidates.subList(start, Math.min(start + 100, candidates.size()));
            var vectors = provider.generateEmbeddings(batch.stream().map(CodeChunk::getContent).toList());
            if (vectors == null || vectors.size() != batch.size()) throw new IllegalStateException("Embedding count mismatch");
            for (int i = 0; i < batch.size(); i++) {
                var vector = vectors.get(i);
                if (vector == null || vector.length != dimensions) throw new IllegalStateException("Expected " + dimensions + " dimensions");
                boolean nonzero = false;
                for (float value : vector) {
                    if (!Float.isFinite(value)) throw new IllegalStateException("Non-finite embedding");
                    nonzero |= value != 0;
                }
                if (!nonzero) throw new IllegalStateException("Cannot cosine-search a zero vector");
                var embedding = new Embedding();
                embedding.setCodeChunk(batch.get(i));
                embedding.setEmbedding(vector);
                embedding.setModel(model);
                embedding.setDimensions(dimensions);
                result.add(embedding);
            }
        }
        return List.copyOf(result);
    }

    /** Caller holds the repository writer lock. An embedding-model migration is a separate operation. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void checkCompatibility(UUID repo, List<Embedding> prepared) {
        if (prepared.isEmpty()) return;
        String model = prepared.getFirst().getModel();
        if (!model.equals(provider.getModelName()) || provider.getDimensions() != Embedding.STORAGE_DIMENSIONS ||
                Boolean.TRUE.equals(db.queryForObject("""
                        select exists(select 1 from embeddings e join code_chunks c on c.id=e.code_chunk_id
                        join repository_files f on f.id=c.repository_file_id where f.repository_id=?
                        and (e.model<>? or e.dimensions<>?))
                        """, Boolean.class, repo, model, Embedding.STORAGE_DIMENSIONS))) throw new IllegalStateException("Repository embedding model mismatch");
    }

    @Transactional(propagation = Propagation.NEVER)
    public Embedding generateForChunk(UUID id) {
        var repos = db.queryForList("""
                select f.repository_id from repository_files f join code_chunks c on c.repository_file_id=f.id
                where c.id=?
                """, UUID.class, id);
        if (repos.isEmpty()) throw new IllegalArgumentException("Code chunk not found");
        return generateForChunk(id, repos.getFirst());
    }

    @Transactional(propagation = Propagation.NEVER)
    public Embedding generateForChunk(UUID id, UUID repositoryId) {
        var ticket = writer.begin(repositoryId);
        var chunk = chunks.findByIdAndRepositoryFileRepositoryId(id, repositoryId)
                .orElseThrow(() -> new ResourceNotFoundException("Code chunk not found"));
        return refresh(ticket, prepare(List.of(chunk))).getFirst();
    }

    @Transactional(propagation = Propagation.NEVER)
    public int generateForRepository(UUID repo) {
        var ticket = writer.begin(repo);
        var prepared = prepare(chunks.findAllByRepositoryFileRepositoryId(repo));
        return refresh(ticket, prepared).size();
    }

    private List<Embedding> refresh(RepositoryWriter.Ticket ticket, List<Embedding> prepared) {
        return tx.execute(status -> {
            writer.lock(ticket);
            checkCompatibility(ticket.repositoryId(), prepared);
            var rows = new ArrayList<Embedding>();
            for (var candidate : prepared) {
                var row = embeddings.findByCodeChunkId(candidate.getCodeChunk().getId()).orElse(candidate);
                row.setModel(candidate.getModel());
                row.setDimensions(candidate.getDimensions());
                row.setEmbedding(candidate.getEmbedding());
                rows.add(row);
            }
            return embeddings.saveAllAndFlush(rows);
        });
    }
}
