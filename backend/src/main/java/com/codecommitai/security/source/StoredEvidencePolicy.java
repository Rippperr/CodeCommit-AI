package com.codecommitai.security.source;

import com.codecommitai.repository.dto.RepositoryEvidence;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

@Service
public class StoredEvidencePolicy {
    private final NamedParameterJdbcTemplate db;

    private record CurrentChunk(String path, String fileName, String content) {}

    public StoredEvidencePolicy(NamedParameterJdbcTemplate db) {
        this.db = db;
    }

    public <T extends RepositoryEvidence> List<T> filter(UUID repositoryId, List<T> results) {
        var scoped = RepositoryEvidence.requireScope(repositoryId, results);
        var ids = scoped.stream().map(RepositoryEvidence::chunkId).filter(Objects::nonNull).distinct().toList();
        if (ids.isEmpty()) return List.of();
        Map<UUID, CurrentChunk> verified = new HashMap<>();
        // Check the file and its current fragments from the same query snapshot.
        db.query("""
                select f.path, f.file_name,
                    case when octet_length(f.content) <= :maxBytes then f.content end as content,
                    array_agg(c.id order by c.id) as chunk_ids,
                    array_agg(case when octet_length(c.content) <= :maxBytes then c.content end
                        order by c.id) as fragments
                from repository_files f join code_chunks c on c.repository_file_id=f.id
                where f.repository_id=:repositoryId and c.id in (:ids)
                group by f.id
                """, Map.of("repositoryId", repositoryId, "ids", ids, "maxBytes", SensitiveSourcePolicy.MAX_SOURCE_BYTES), row -> {
            String path = row.getString("path");
            String fileName = row.getString("file_name");
            if (SensitiveSourcePolicy.allowedPath(fileName)
                    && SensitiveSourcePolicy.safeSource(path, row.getString("content"))) {
                var chunkIds = row.getArray("chunk_ids");
                var fragments = row.getArray("fragments");
                try {
                    var currentIds = (Object[]) chunkIds.getArray();
                    var currentFragments = (Object[]) fragments.getArray();
                    for (int i = 0; i < currentIds.length; i++) {
                        verified.put((UUID) currentIds[i], new CurrentChunk(path, fileName, (String) currentFragments[i]));
                    }
                } finally {
                    chunkIds.free();
                    fragments.free();
                }
            }
        });
        return scoped.stream().filter(result -> new CurrentChunk(result.filePath(), result.fileName(), result.content())
                .equals(verified.get(result.chunkId()))
                && SensitiveSourcePolicy.safeText(result.content())).toList();
    }
}
