package com.devpulse.repository;

import com.devpulse.entity.PullRequest;
import com.devpulse.entity.enums.PullRequestState;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface PullRequestRepository extends JpaRepository<PullRequest, Long> {
    Page<PullRequest> findByRepositoryId(Long repositoryId, Pageable pageable);
    List<PullRequest> findByRepositoryId(Long repositoryId);
    List<PullRequest> findByRepositoryProjectId(Long projectId);
    Optional<PullRequest> findByRepositoryIdAndPrNumber(Long repositoryId, Integer prNumber);
    long countByRepositoryProjectIdAndCreatedAtBetween(Long projectId, Instant start, Instant end);
    long countByRepositoryProjectIdAndStateAndMergedAtBetween(Long projectId, PullRequestState state, Instant start, Instant end);

    @Query("SELECT p.state, COUNT(p) FROM PullRequest p WHERE (:projectId IS NULL OR p.repository.project.id = :projectId) GROUP BY p.state")
    List<Object[]> countGroupedByState(@Param("projectId") Long projectId);

    @Query("SELECT p.repository.id, p.state, COUNT(p) FROM PullRequest p WHERE (:projectId IS NULL OR p.repository.project.id = :projectId) GROUP BY p.repository.id, p.state")
    List<Object[]> countGroupedByRepositoryAndState(@Param("projectId") Long projectId);

    @Query("SELECT p.author.id, p.state, COUNT(p) FROM PullRequest p " +
           "WHERE p.author IS NOT NULL AND p.createdAt >= :cutoff " +
           "AND (:projectId IS NULL OR p.repository.project.id = :projectId) GROUP BY p.author.id, p.state")
    List<Object[]> aggregateDeveloperPrsSince(@Param("projectId") Long projectId, @Param("cutoff") Instant cutoff);

    @Query("SELECT p.createdAt, p.mergedAt, p.closedAt, p.state FROM PullRequest p " +
           "WHERE p.createdAt >= :cutoff AND (:projectId IS NULL OR p.repository.project.id = :projectId)")
    List<Object[]> findPrDatesSince(@Param("projectId") Long projectId, @Param("cutoff") Instant cutoff);

    @Query("SELECT COALESCE(p.githubCreatedAt, p.createdAt), p.mergedAt, p.closedAt, p.state, " +
           "p.additions, p.deletions, p.reviewCommentsCount, p.author.id " +
           "FROM PullRequest p WHERE (:projectId IS NULL OR p.repository.project.id = :projectId)")
    List<Object[]> findPrAnalyticsProjections(@Param("projectId") Long projectId);

    List<PullRequest> findByRepositoryIdAndPrNumberIn(Long repositoryId, java.util.Collection<Integer> prNumbers);

    @org.springframework.data.jpa.repository.EntityGraph(attributePaths = {"repository", "repository.project", "author"})
    @Query("SELECT p FROM PullRequest p WHERE " +
           "(:filterByProjects = false OR p.repository.project.id IN :projectIds) " +
           "AND (:projectId IS NULL OR p.repository.project.id = :projectId)")
    Page<PullRequest> findAccessiblePullRequests(
            @Param("filterByProjects") boolean filterByProjects,
            @Param("projectIds") java.util.Collection<Long> projectIds,
            @Param("projectId") Long projectId,
            Pageable pageable
    );
}
