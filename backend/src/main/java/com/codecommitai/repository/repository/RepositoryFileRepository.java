package com.codecommitai.repositoryfile.repository;

import com.codecommitai.repositoryfile.entity.RepositoryFile;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface RepositoryFileRepository
        extends JpaRepository<RepositoryFile, UUID> {

    Optional<RepositoryFile> findByRepositoryIdAndPath(
            UUID repositoryId,
            String path
    );

    boolean existsByRepositoryIdAndPath(
            UUID repositoryId,
            String path
    );

    List<RepositoryFile> findAllByRepositoryId(
            UUID repositoryId
    );

    @org.springframework.data.jpa.repository.Query("""
            select f from RepositoryFile f where f.repository.id=:repo and f.chunkerVersion < :version
            and (lower(trim(f.extension)) in ('java','.java') or lower(f.path) like '%.java'
                 or lower(f.fileName) like '%.java') order by f.path
            """)
    List<RepositoryFile> outdatedJava(UUID repo, int version);

    void deleteAllByRepositoryId(UUID repositoryId);
}
