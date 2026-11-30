package com.codecommitai.repositoryfile.service;

import com.codecommitai.exception.ResourceNotFoundException;
import com.codecommitai.github.dto.GitHubTreeResponse;
import com.codecommitai.github.service.GitHubService;
import com.codecommitai.repository.dto.RepositoryFileChangeSet;
import com.codecommitai.repository.entity.Repository;
import com.codecommitai.repository.repository.RepositoryRepository;
import com.codecommitai.repositoryfile.entity.RepositoryFile;
import com.codecommitai.repositoryfile.repository.RepositoryFileRepository;
import com.codecommitai.security.source.SensitiveSourcePolicy;
import org.springframework.stereotype.Service;
import java.nio.charset.StandardCharsets;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;

@Service
public class RepositoryFileService {

    private final RepositoryRepository repositoryRepository;
    private final RepositoryFileRepository repositoryFileRepository;
    private final GitHubService gitHubService;

    private static final Set<String> SUPPORTED_EXTENSIONS = Set.of(
            "java",
            "js",
            "jsx",
            "ts",
            "tsx",
            "html",
            "htm",
            "css",
            "scss",
            "sass",
            "less",
            "json",
            "xml",
            "yaml",
            "yml",
            "properties",
            "sql",
            "md",
            "txt",
            "py",
            "c",
            "h",
            "cpp",
            "cc",
            "cxx",
            "hpp",
            "cs",
            "go",
            "rs",
            "php",
            "rb",
            "swift",
            "kt",
            "kts",
            "dart",
            "sh",
            "bash",
            "zsh",
            "ps1",
            "bat",
            "cmd",
            "vue",
            "svelte"
    );

    private static final Set<String> EXTENSIONLESS_FILES = Set.of(
            "license",
            "dockerfile",
            "makefile",
            "jenkinsfile",
            "vagrantfile",
            "procfile",
            ".gitignore",
            ".gitattributes",
            ".dockerignore",
            ".editorconfig",
            ".nvmrc",
            ".prettierrc",
            ".eslintrc",
            "readme"
    );

    private static final Set<String> EXCLUDED_DIRECTORIES = Set.of(
            ".git/",
            "node_modules/",
            "target/",
            "build/",
            "dist/",
            "out/",
            ".idea/",
            ".vscode/",
            "__pycache__/",
            ".gradle/",
            "coverage/",
            ".next/",
            ".nuxt/",
            "vendor/"
    );

    private static final Set<String> EXCLUDED_FILES = Set.of(
            "package-lock.json",
            "yarn.lock",
            "pnpm-lock.yaml",
            "composer.lock",
            "gradle.lockfile"
    );

    public RepositoryFileService(
            RepositoryRepository repositoryRepository,
            RepositoryFileRepository repositoryFileRepository,
            GitHubService gitHubService
    ) {
        this.repositoryRepository = repositoryRepository;
        this.repositoryFileRepository = repositoryFileRepository;
        this.gitHubService = gitHubService;
    }

    public RepositoryFileChangeSet discoverFilesWithChanges(UUID repositoryId) {
        Repository repository = repositoryRepository.findById(repositoryId)
                .orElseThrow(() ->
                        new IllegalArgumentException(
                                "Repository not found: " + repositoryId
                        )
                );

        return discover(repository, branch -> gitHubService.getRepositoryTree(
                repository.getOwner(), repository.getName(), branch));
    }

    public RepositoryFileChangeSet discoverPublicFilesWithChanges(Repository repository) {
        gitHubService.requirePublicSource(repository);
        return discover(repository, branch -> gitHubService.getPublicRepositoryTree(repository, branch));
    }

    private RepositoryFileChangeSet discover(Repository repository, Function<String, GitHubTreeResponse> readTree) {
        String branch = repository.getDefaultBranch();

        if (branch == null || branch.isBlank()) {
            branch = "main";
        }
        if (!SensitiveSourcePolicy.allowedHttpPath(branch)) {
            throw new ResourceNotFoundException("Source unavailable");
        }

        GitHubTreeResponse tree = readTree.apply(branch);

        if (tree == null || tree.tree() == null || !Boolean.FALSE.equals(tree.truncated())
                || tree.sha() == null || tree.sha().isBlank()) {
            throw new IllegalStateException("Incomplete GitHub tree");
        }
        var active = new java.util.HashMap<String, RepositoryFile>();
        repositoryFileRepository.findAllByRepositoryId(repository.getId()).forEach(file -> active.put(file.getPath(), file));
        List<RepositoryFile> added = new ArrayList<>(), changed = new ArrayList<>(), unchanged = new ArrayList<>();
        Set<String> paths = new HashSet<>();
        for (var entry : tree.tree()) {
            if (entry == null || entry.path() == null || entry.path().isBlank() || !paths.add(entry.path())
                    || entry.type() == null || !Set.of("blob", "tree", "commit").contains(entry.type())
                    || entry.sha() == null || entry.sha().isBlank() || !SensitiveSourcePolicy.safeText(entry.sha())) {
                throw new IllegalStateException("Invalid GitHub tree entry");
            }
            if (!entry.type().equals("blob") || !("100644".equals(entry.mode()) || "100755".equals(entry.mode()))
                    || entry.size() == null || entry.size() < 0 || entry.size() > SensitiveSourcePolicy.MAX_SOURCE_BYTES
                    || !isSupportedFile(entry.path())) continue;
            RepositoryFile previous = active.get(entry.path());
            if (previous != null && entry.sha().equals(previous.getGithubSha())
                    && previous.getContent() != null
                    && (previous.getChunkerVersion() > 0
                    || RepositoryFileContentService.matchesBlob(previous.getContent().getBytes(StandardCharsets.UTF_8), entry.sha()))) {
                if (SensitiveSourcePolicy.allowedPath(previous.getFileName())
                        && SensitiveSourcePolicy.safeSource(previous.getPath(), previous.getContent())) {
                    unchanged.add(active.remove(entry.path()));
                }
                continue;
            }
            active.remove(entry.path());
            // Candidates are detached. Discovery must never dirty an active JPA entity.
            var candidate = createRepositoryFile(repository, entry);
            candidate.setPendingGithubSha(entry.sha());
            if (previous == null) {
                added.add(candidate);
            } else {
                candidate.setId(previous.getId());
                candidate.setGithubSha(previous.getGithubSha());
                candidate.setContent(previous.getContent());
                changed.add(candidate);
            }
        }
        return new RepositoryFileChangeSet(added, changed, unchanged, List.copyOf(active.values()));
    }

    /**
     * Compatibility method for existing callers.
     */
    public List<RepositoryFile> discoverFiles(UUID repositoryId) {
        return discoveredFiles(discoverFilesWithChanges(repositoryId));
    }

    public List<RepositoryFile> discoverPublicFiles(Repository repository) {
        var changes = discoverPublicFilesWithChanges(repository);
        gitHubService.requirePublicSource(repository);
        return discoveredFiles(changes);
    }

    private List<RepositoryFile> discoveredFiles(RepositoryFileChangeSet changeSet) {
        List<RepositoryFile> files = new ArrayList<>();

        files.addAll(changeSet.newFiles());
        files.addAll(changeSet.modifiedFiles());
        files.addAll(changeSet.unchangedFiles());

        return files;
    }

    private RepositoryFile createRepositoryFile(
            Repository repository,
            GitHubTreeResponse.TreeEntry entry
    ) {

        RepositoryFile repositoryFile = new RepositoryFile();

        repositoryFile.setRepository(repository);
        repositoryFile.setPath(entry.path());
        repositoryFile.setFileName(extractFileName(entry.path()));
        repositoryFile.setExtension(extractExtension(entry.path()));
        repositoryFile.setLanguage(detectLanguage(entry.path()));

        /*
         * Do not set githubSha here.
         *
         * It will be committed only after successful indexing.
         */
        repositoryFile.setGithubSha(null);

        repositoryFile.setFileSizeBytes(entry.size());

        return repositoryFile;
    }

    private boolean isSupportedFile(String path) {

        if (!SensitiveSourcePolicy.allowedPath(path)) {
            return false;
        }

        String normalizedPath =
                path.replace('\\', '/')
                        .toLowerCase(Locale.ROOT);

        for (String directory : EXCLUDED_DIRECTORIES) {

            if (normalizedPath.contains("/" + directory)
                    || normalizedPath.startsWith(directory)) {
                return false;
            }
        }

        String fileName = extractFileName(normalizedPath);

        if (EXCLUDED_FILES.contains(fileName)) {
            return false;
        }

        String extension = extractExtension(normalizedPath);

        if (extension == null || extension.isBlank()) {
            return EXTENSIONLESS_FILES.contains(fileName);
        }

        return SUPPORTED_EXTENSIONS.contains(extension);
    }

    private String extractFileName(String path) {

        int slashIndex = path.lastIndexOf('/');

        if (slashIndex < 0) {
            return path;
        }

        return path.substring(slashIndex + 1);
    }

    private String extractExtension(String path) {

        String fileName = extractFileName(path);

        int dotIndex = fileName.lastIndexOf('.');

        if (dotIndex <= 0 || dotIndex == fileName.length() - 1) {
            return "";
        }

        return fileName.substring(dotIndex + 1)
                .toLowerCase(Locale.ROOT);
    }

    private String detectLanguage(String path) {

        String fileName =
                extractFileName(path)
                        .toLowerCase(Locale.ROOT);

        String extension = extractExtension(path);

        return switch (extension) {

            case "java" -> "Java";

            case "js" -> "JavaScript";

            case "jsx" -> "JavaScript React";

            case "ts" -> "TypeScript";

            case "tsx" -> "TypeScript React";

            case "html", "htm" -> "HTML";

            case "css" -> "CSS";

            case "scss" -> "SCSS";

            case "sass" -> "Sass";

            case "less" -> "Less";

            case "json" -> "JSON";

            case "xml" -> "XML";

            case "yaml", "yml" -> "YAML";

            case "properties" -> "Properties";

            case "sql" -> "SQL";

            case "md" -> "Markdown";

            case "txt" -> "Text";

            case "py" -> "Python";

            case "c" -> "C";

            case "h" -> "C Header";

            case "cpp", "cc", "cxx" -> "C++";

            case "hpp" -> "C++ Header";

            case "cs" -> "C#";

            case "go" -> "Go";

            case "rs" -> "Rust";

            case "php" -> "PHP";

            case "rb" -> "Ruby";

            case "swift" -> "Swift";

            case "kt", "kts" -> "Kotlin";

            case "dart" -> "Dart";

            case "sh", "bash", "zsh" -> "Shell";

            case "ps1" -> "PowerShell";

            case "bat", "cmd" -> "Batch";

            case "vue" -> "Vue";

            case "svelte" -> "Svelte";

            default -> switch (fileName) {

                case "dockerfile" -> "Dockerfile";

                case "makefile" -> "Makefile";

                case "jenkinsfile" -> "Jenkinsfile";

                case "license" -> "License";

                case "readme" -> "Markdown";

                default -> "Unknown";
            };
        };
    }
}
