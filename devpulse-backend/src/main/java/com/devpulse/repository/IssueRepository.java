package com.devpulse.repository;

import com.devpulse.entity.Issue;
import com.devpulse.entity.enums.IssueStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.lang.Nullable;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface IssueRepository extends JpaRepository<Issue, Long>, JpaSpecificationExecutor<Issue> {
    @Override
    @EntityGraph(attributePaths = {"project", "repository", "reporter", "assignee", "resolvedBy"})
    Page<Issue> findAll(@Nullable Specification<Issue> spec, Pageable pageable);

    long countByProjectId(Long projectId);
    long countByProjectIdAndStatusIn(Long projectId, Collection<IssueStatus> statuses);
    long countByProjectIdAndStatusInAndResolvedAtBetween(Long projectId, Collection<IssueStatus> statuses, Instant start, Instant end);
    boolean existsByIssueKeyIgnoreCase(String issueKey);
    Optional<Issue> findByRepositoryIdAndExternalIssueNumber(Long repositoryId, Integer externalIssueNumber);
    Page<Issue> findByRepositoryId(Long repositoryId, Pageable pageable);
    List<Issue> findByProjectId(Long projectId);

    @EntityGraph(attributePaths = {"project", "repository", "reporter", "assignee", "resolvedBy"})
    @Query("SELECT i FROM Issue i WHERE i.project.id = :projectId ORDER BY i.createdAt DESC")
    List<Issue> findByProjectIdWithRelations(@Param("projectId") Long projectId);

    @Query("SELECT i.status, COUNT(i) FROM Issue i WHERE (:projectId IS NULL OR i.project.id = :projectId) GROUP BY i.status")
    List<Object[]> countGroupedByStatus(@Param("projectId") Long projectId);

    @Query("SELECT i.repository.id, COUNT(i) FROM Issue i WHERE i.repository IS NOT NULL AND (:projectId IS NULL OR i.project.id = :projectId) GROUP BY i.repository.id")
    List<Object[]> countGroupedByRepository(@Param("projectId") Long projectId);

    @Query("SELECT i.assignee.id, COUNT(i) FROM Issue i WHERE i.assignee IS NOT NULL AND (:projectId IS NULL OR i.project.id = :projectId) GROUP BY i.assignee.id")
    List<Object[]> countAssignedGroupedByDeveloper(@Param("projectId") Long projectId);

    @Query("SELECT i.createdAt, i.resolvedAt, i.status, i.assignee.id, i.resolvedBy.id FROM Issue i WHERE (:projectId IS NULL OR i.project.id = :projectId)")
    List<Object[]> findIssueAnalyticsProjections(@Param("projectId") Long projectId);
}
