package com.codecommitai.repositoryfile.controller;

import com.codecommitai.repository.service.OwnedRepositoryOperations;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/repositories")
public class RepositoryFileController {

    private final OwnedRepositoryOperations operations;

    public RepositoryFileController(OwnedRepositoryOperations operations) {
        this.operations = operations;
    }

    @PostMapping("/{repositoryId}/files/discover")
    public ResponseEntity<List<DiscoveredFile>> discoverFiles(
            @PathVariable UUID repositoryId
    ) {
        return ResponseEntity.ok(operations.discoverFiles(repositoryId).stream()
                .map(file -> new DiscoveredFile(file.getId(), repositoryId, file.getPath(), file.getFileName(),
                        file.getExtension(), file.getLanguage(), file.getGithubSha(), file.getPendingGithubSha(),
                        file.getFileSizeBytes()))
                .toList());
    }

    public record DiscoveredFile(UUID id, UUID repositoryId, String path, String fileName, String extension,
                                 String language, String githubSha, String pendingGithubSha, Long fileSizeBytes) {}
}
