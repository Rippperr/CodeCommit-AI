package com.codecommitai.codechunk.service;

import com.codecommitai.codechunk.entity.CodeChunk;
import com.codecommitai.embedding.entity.Embedding;
import com.codecommitai.embedding.repository.EmbeddingRepository;
import com.codecommitai.embedding.service.EmbeddingService;
import com.codecommitai.indexing.service.RepositoryWriter;
import com.codecommitai.repositoryfile.entity.RepositoryFile;
import com.codecommitai.repositoryfile.repository.RepositoryFileRepository;
import com.codecommitai.security.source.SensitiveSourcePolicy;
import jakarta.persistence.EntityManager;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.codecommitai.repositoryfile.service.RepositoryFileContentService;
import java.nio.charset.StandardCharsets;
import java.util.ConcurrentModificationException;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/** Candidates live in memory until a short, fenced transaction publishes one complete file. */
@Service
public class FilePublication {
    public static final int VERSION = 1;
    public record Revision(UUID id, String sha, String content) {
        static Revision of(RepositoryFile file) {
            return new Revision(file.getId(), file.getGithubSha(), file.getContent());
        }
    }
    public record Plan(Revision expected, RepositoryFile candidate, List<CodeChunk> chunks, String outcome) {}
    public record Prepared(Plan plan, List<Embedding> embeddings) {}

    private final CodeChunkService chunker;
    private final EmbeddingService embeddingService;
    private final RepositoryFileRepository files;
    private final EmbeddingRepository embeddings;
    private final RepositoryWriter writer;
    private final JdbcTemplate db;
    private final EntityManager em;

    public FilePublication(CodeChunkService chunker, EmbeddingService embeddingService, RepositoryFileRepository files,
                           EmbeddingRepository embeddings, RepositoryWriter writer, JdbcTemplate db, EntityManager em) {
        this.chunker = chunker;
        this.embeddingService = embeddingService;
        this.files = files;
        this.embeddings = embeddings;
        this.writer = writer;
        this.db = db;
        this.em = em;
    }

    public Plan plan(RepositoryFile snapshot, String content, String targetSha) {
        if (content == null || targetSha == null || targetSha.isBlank()) throw new IllegalArgumentException("Missing verified source");
        SensitiveSourcePolicy.requireSource(snapshot.getPath(), content);
        byte[] sourceBytes = content.getBytes(StandardCharsets.UTF_8);
        if (!RepositoryFileContentService.matchesBlob(sourceBytes, targetSha))
            throw new IllegalArgumentException("Candidate text does not match target blob revision");
        var candidate = new RepositoryFile();
        candidate.setId(snapshot.getId());
        candidate.setRepository(snapshot.getRepository());
        candidate.setPath(snapshot.getPath());
        candidate.setFileName(snapshot.getFileName());
        candidate.setLanguage(snapshot.getLanguage());
        candidate.setExtension(snapshot.getExtension());
        candidate.setContent(content);
        candidate.setFileSizeBytes((long) sourceBytes.length);
        candidate.setGithubSha(targetSha);
        var chunks = content.isBlank() ? List.<CodeChunk>of() : List.copyOf(chunker.prepare(candidate));
        var sourceLines = content.lines().toList();
        for (int i = 0; i < chunks.size(); i++) {
            var c = chunks.get(i);
            if (c.getChunkIndex() != i || c.getRepositoryFile() != candidate || c.getContent().isBlank()
                    || c.getStartLine() < 1 || c.getEndLine() < c.getStartLine() || c.getEndLine() > sourceLines.size())
                throw new IllegalStateException("Invalid candidate chunk");
            if (!c.getContent().replace("\r\n", "\n").equals(
                    String.join("\n", sourceLines.subList(c.getStartLine() - 1, c.getEndLine()))))
                throw new IllegalStateException("Candidate source range mismatch");
        }
        String outcome;
        if (chunks.isEmpty()) outcome = "EMPTY";
        else if (!chunker.isJavaFile(candidate)) outcome = "FIXED";
        else outcome = chunks.getFirst().getChunkType() == null ? "JAVA_FALLBACK" : "JAVA_SYNTAX";
        return new Plan(Revision.of(snapshot), candidate, chunks, outcome);
    }

    @Transactional(propagation = Propagation.NEVER)
    public Prepared prepare(RepositoryFile snapshot, String source, String sha) {
        var plan = plan(snapshot, source, sha);
        return new Prepared(plan, embeddingService.prepare(plan.chunks()));
    }

    @Transactional
    public int publish(RepositoryWriter.Ticket ticket, Prepared prepared) {
        var plan = prepared.plan();
        var candidate = plan.candidate();
        if (!candidate.getRepository().getId().equals(ticket.repositoryId())) throw new IllegalArgumentException("Wrong repository");
        writer.lock(ticket);
        checkRevision(ticket.repositoryId(), candidate.getPath(), plan.expected());
        embeddingService.checkCompatibility(ticket.repositoryId(), prepared.embeddings());
        if (plan.chunks().size() != prepared.embeddings().size()) throw new IllegalStateException("Incomplete generation");
        for (int i = 0; i < plan.chunks().size(); i++) {
            if (prepared.embeddings().get(i).getCodeChunk() != plan.chunks().get(i))
                throw new IllegalStateException("Embedding order mismatch");
        }
        // A request-scoped persistence context may still contain the discovery snapshot.
        em.clear();
        RepositoryFile active = plan.expected().id() == null ? candidate : files.findById(plan.expected().id()).orElseThrow();
        active.setContent(candidate.getContent());
        active.setGithubSha(candidate.getGithubSha());
        active.setFileName(candidate.getFileName());
        active.setExtension(candidate.getExtension());
        active.setLanguage(candidate.getLanguage());
        active.setFileSizeBytes(candidate.getFileSizeBytes());
        active.markPublished(VERSION, plan.outcome());
        files.saveAndFlush(active);
        plan.chunks().forEach(c -> c.setRepositoryFile(active));
        chunker.replace(active, plan.chunks());
        embeddings.saveAllAndFlush(prepared.embeddings());
        return plan.chunks().size();
    }

    @Transactional
    public void deleteMissing(RepositoryWriter.Ticket ticket, List<RepositoryFile> missing) {
        writer.lock(ticket);
        for (var file : missing) {
            checkRevision(ticket.repositoryId(), file.getPath(), Revision.of(file));
            db.update("delete from repository_files where repository_id=? and id=?", ticket.repositoryId(), file.getId());
        }
    }

    private void checkRevision(UUID repo, String path, Revision expected) {
        var rows = db.query("select id,github_sha,content from repository_files where repository_id=? and path=? for update",
                (rs, i) -> new Revision(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3)), repo, path);
        Revision actual = rows.isEmpty() ? new Revision(null, null, null) : rows.getFirst();
        if (!Objects.equals(expected, actual)) throw new ConcurrentModificationException("File source revision changed");
    }
}
