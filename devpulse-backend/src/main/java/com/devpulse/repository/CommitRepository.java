package com.devpulse.repository;

import com.devpulse.entity.Commit;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;

public interface CommitRepository extends JpaRepository<Commit, Long> {
    Page<Commit> findByRepositoryId(Long repositoryId, Pageable pageable);
    List<Commit> findByRepositoryId(Long repositoryId);
    List<Commit> findByRepositoryProjectId(Long projectId);
    boolean existsByRepositoryIdAndCommitSha(Long repositoryId, String commitSha);
    java.util.Optional<Commit> findByRepositoryIdAndCommitSha(Long repositoryId, String commitSha);
    long countByRepositoryProjectIdAndCommittedAtBetween(Long projectId, Instant start, Instant end);

    @Query("SELECT COUNT(c) FROM Commit c WHERE (:projectId IS NULL OR c.repository.project.id = :projectId)")
    long countByOptionalProjectId(@Param("projectId") Long projectId);

    @Query("SELECT c.repository.id, COUNT(c) FROM Commit c WHERE (:projectId IS NULL OR c.repository.project.id = :projectId) GROUP BY c.repository.id")
    List<Object[]> countGroupedByRepository(@Param("projectId") Long projectId);

    @Query("SELECT c.repository.project.id, COUNT(c) FROM Commit c GROUP BY c.repository.project.id")
    List<Object[]> countGroupedByProject();

    @Query("SELECT c.author.id, COUNT(c), COALESCE(SUM(c.additions), 0), COALESCE(SUM(c.deletions), 0) " +
           "FROM Commit c WHERE c.author IS NOT NULL AND c.committedAt >= :cutoff " +
           "AND (:projectId IS NULL OR c.repository.project.id = :projectId) GROUP BY c.author.id")
    List<Object[]> aggregateDeveloperCommitsSince(@Param("projectId") Long projectId, @Param("cutoff") Instant cutoff);

    @Query("SELECT c.committedAt FROM Commit c WHERE c.committedAt >= :cutoff " +
           "AND (:projectId IS NULL OR c.repository.project.id = :projectId)")
    List<Instant> findCommitTimestampsSince(@Param("projectId") Long projectId, @Param("cutoff") Instant cutoff);

    @Query("SELECT c.committedAt, COALESCE(c.additions, 0), COALESCE(c.deletions, 0) FROM Commit c " +
           "WHERE c.committedAt >= :cutoff AND (:projectId IS NULL OR c.repository.project.id = :projectId)")
    List<Object[]> findCommitStatsSince(@Param("projectId") Long projectId, @Param("cutoff") Instant cutoff);

    @Query("SELECT c.commitSha FROM Commit c WHERE c.repository.id = :repositoryId AND c.commitSha IN :shas " +
           "AND (c.additions > 0 OR c.deletions > 0 OR c.changedFiles > 0)")
    List<String> findExistingEnrichedCommitShas(
            @Param("repositoryId") Long repositoryId,
            @Param("shas") java.util.Collection<String> shas
    );

    @Query("SELECT c.commitSha FROM Commit c WHERE c.repository.id = :repositoryId AND c.commitSha IN :shas")
    List<String> findExistingCommitShas(
            @Param("repositoryId") Long repositoryId,
            @Param("shas") java.util.Collection<String> shas
    );
}
