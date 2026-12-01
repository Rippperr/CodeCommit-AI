package com.codecommitai.analysis.api;

import com.codecommitai.analysis.dependency.DependencyAnalysis;
import com.codecommitai.codechunk.service.FilePublication;
import com.codecommitai.repositoryfile.service.RepositoryFileContentService;
import com.codecommitai.security.source.SensitiveSourcePolicy;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.*;

@Service
public class AnalysisSnapshot {
    // Account for contradictory metadata and legacy rows before testing publication eligibility.
    private static final String FROM = """
             from repository_files where repository_id=? and
             (right(lower(path),5)='.java' or right(lower(file_name),5)='.java'
              or lower(extension) ~ '^[[:space:][:cntrl:]]*[.]*java[[:space:][:cntrl:]]*$'
              or lower(language)='java'
              or chunking_outcome in ('JAVA_SYNTAX','JAVA_FALLBACK'))
            """;
    private final JdbcTemplate db;
    public AnalysisSnapshot(JdbcTemplate db) { this.db = db; }
    public record Capture(String identity, List<DependencyAnalysis.Source> sources, boolean complete, boolean unsupported) {
        public Capture { sources = List.copyOf(sources); }
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ, propagation = Propagation.REQUIRES_NEW)
    public Capture capture(UUID repository) {
        var limits = DependencyAnalysis.Limits.DEFAULT;
        int count = db.queryForObject("""
                select case when count(*) > ? or coalesce(sum(octet_length(content)),0) > ?
                     or max(octet_length(content)) > ? or max(octet_length(path)) > 4096
                     then -1 else count(*) end
                """ + FROM, Integer.class, limits.files(), limits.bytes(), SensitiveSourcePolicy.MAX_SOURCE_BYTES, repository);
        if (count < 0) throw limit();
        var sources = new ArrayList<DependencyAnalysis.Source>(count);
        var revisions = new ArrayList<String>();
        revisions.add("stored-java-v1");
        revisions.add(repository.toString());
        boolean unsupported = db.query("""
                select id,path,file_name,github_sha,content,file_size_bytes,chunker_version,chunking_outcome
                """ + FROM + " order by id", rs -> {
            boolean fallback = false;
            while (rs.next()) {
                String path = rs.getString("path"), name = rs.getString("file_name"), content = rs.getString("content");
                if (rs.getInt("chunker_version") != FilePublication.VERSION || !path.endsWith(".java")
                        || !SensitiveSourcePolicy.allowedHttpPath(path) || !SensitiveSourcePolicy.allowedPath(name)
                        || !path.substring(path.lastIndexOf('/') + 1).equals(name)
                        || !SensitiveSourcePolicy.safeSource(path, content) || content.isBlank()) continue;
                byte[] bytes = content.getBytes(StandardCharsets.UTF_8);
                String sha = rs.getString("github_sha");
                if (!Objects.equals(rs.getObject("file_size_bytes", Long.class), (long) bytes.length)
                        || !RepositoryFileContentService.matchesBlob(bytes, sha)) continue;
                String outcome = rs.getString("chunking_outcome");
                if (!"JAVA_SYNTAX".equals(outcome)) {
                    fallback |= "JAVA_FALLBACK".equals(outcome);
                    continue;
                }
                UUID file = rs.getObject("id", UUID.class);
                sources.add(new DependencyAnalysis.Source(repository, file, path, content));
                revisions.add(file.toString());
                revisions.add(path);
                revisions.add(sha);
            }
            return fallback;
        }, repository);
        boolean complete = sources.size() == count;
        revisions.add(Boolean.toString(complete));
        revisions.add(Boolean.toString(unsupported));
        return new Capture(hash(revisions), sources, complete, unsupported);
    }

    static ResponseStatusException limit() { return new ResponseStatusException(HttpStatus.PAYLOAD_TOO_LARGE); }
    static String hash(List<String> parts) {
        try {
            var digest = MessageDigest.getInstance("SHA-256");
            for (String part : parts) {
                digest.update(part.getBytes(StandardCharsets.UTF_8));
                digest.update((byte) 0); // NUL is excluded by the source policy.
            }
            return HexFormat.of().formatHex(digest.digest());
        } catch (NoSuchAlgorithmException impossible) { throw new IllegalStateException(impossible); }
    }
}
