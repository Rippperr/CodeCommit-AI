package com.codecommitai.repository.repository;

import com.codecommitai.repository.entity.Repository;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface RepositoryRepository extends JpaRepository<Repository, UUID> {

    Optional<Repository> findByGithubId(Long githubId);

    Optional<Repository> findByFullName(String fullName);

    boolean existsByGithubId(Long githubId);

    boolean existsByFullName(String fullName);

    // Explicit equality keeps a null owner parameter from matching unassigned rows.
    @Query("select r from Repository r where r.id = :id and r.ownerUserId = :ownerUserId")
    Optional<Repository> findByIdAndOwnerUserId(@Param("id") UUID id, @Param("ownerUserId") UUID ownerUserId);

    @Query("select r from Repository r where r.ownerUserId = :ownerUserId")
    List<Repository> findAllByOwnerUserId(@Param("ownerUserId") UUID ownerUserId);

    @Query("select (count(r) > 0) from Repository r where r.id = :id and r.ownerUserId = :ownerUserId")
    boolean existsByIdAndOwnerUserId(@Param("id") UUID id, @Param("ownerUserId") UUID ownerUserId);

    @Query("select r from Repository r where r.githubId = :githubId and r.ownerUserId = :ownerUserId")
    Optional<Repository> findByGithubIdAndOwnerUserId(@Param("githubId") Long githubId,
                                                     @Param("ownerUserId") UUID ownerUserId);

    @Query("select r from Repository r where r.fullName = :fullName and r.ownerUserId = :ownerUserId")
    Optional<Repository> findByFullNameAndOwnerUserId(@Param("fullName") String fullName,
                                                       @Param("ownerUserId") UUID ownerUserId);
}
