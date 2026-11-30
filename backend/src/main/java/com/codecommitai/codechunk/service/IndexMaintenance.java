package com.codecommitai.codechunk.service;

import com.codecommitai.indexing.service.RepositoryWriter;
import com.codecommitai.repositoryfile.entity.RepositoryFile;
import com.codecommitai.repositoryfile.repository.RepositoryFileRepository;
import com.codecommitai.repositoryfile.service.RepositoryFileContentService;
import com.codecommitai.security.source.SensitiveSourcePolicy;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Service
public class IndexMaintenance {
    public record Preview(UUID fileId, String path, String sha, String outcome, int candidateChunks) {}
    private final RepositoryFileRepository files;
    private final FilePublication publication;
    private final RepositoryWriter writer;

    public IndexMaintenance(RepositoryFileRepository files, FilePublication publication,
                            RepositoryWriter writer) {
        this.files = files;
        this.publication = publication;
        this.writer = writer;
    }

    private boolean verified(RepositoryFile file) {
        return file.getContent() != null && RepositoryFileContentService.matchesBlob(
                file.getContent().getBytes(StandardCharsets.UTF_8), file.getGithubSha());
    }

    public List<Preview> upgradeJava(UUID repo, boolean dryRun) {
        var selected = outdated(repo);
        if (selected.isEmpty()) return List.of();
        RepositoryWriter.Ticket ticket = null;
        if (!dryRun) {
            ticket = writer.begin(repo);
            selected = outdated(repo);
        }
        var results = new ArrayList<Preview>();
        for (var file : selected) {
            if (!SensitiveSourcePolicy.safeSource(file.getPath(), file.getContent())
                    || (file.getGithubSha() != null && !SensitiveSourcePolicy.safeText(file.getGithubSha()))) {
                // Do not report prohibited paths, hashes, or source in the preview.
                continue;
            }
            if (!verified(file)) {
                results.add(new Preview(file.getId(), file.getPath(), file.getGithubSha(), "UNVERIFIED_SOURCE", 0));
                continue;
            }
            FilePublication.Plan plan;
            if (dryRun) {
                plan = publication.plan(file, file.getContent(), file.getGithubSha());
            } else {
                var prepared = publication.prepare(file, file.getContent(), file.getGithubSha());
                publication.publish(ticket, prepared);
                plan = prepared.plan();
            }
            results.add(new Preview(file.getId(), file.getPath(), file.getGithubSha(), plan.outcome(), plan.chunks().size()));
        }
        return results;
    }

    private List<RepositoryFile> outdated(UUID repo) {
        return files.outdatedJava(repo, FilePublication.VERSION);
    }

    public int chunkFile(UUID fileId) {
        return chunkFile(files.findById(fileId).orElseThrow());
    }

    public int chunkFile(RepositoryFile file) {
        SensitiveSourcePolicy.requireSource(file.getPath(), file.getContent());
        return rebuild(writer.begin(file.getRepository().getId()), file);
    }

    public int chunkRepository(UUID repo) {
        var ticket = writer.begin(repo);
        int count = 0;
        for (var file : files.findAllByRepositoryId(repo)) {
            if (SensitiveSourcePolicy.safeSource(file.getPath(), file.getContent())) count += rebuild(ticket, file);
        }
        return count;
    }

    private int rebuild(RepositoryWriter.Ticket ticket, RepositoryFile file) {
        if (!verified(file)) throw new IllegalStateException("Stored source does not match indexed revision");
        return publication.publish(ticket, publication.prepare(file, file.getContent(), file.getGithubSha()));
    }
}
