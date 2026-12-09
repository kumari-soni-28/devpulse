package com.devpulse.repository;

import com.devpulse.entity.AiCodeReview;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.Optional;

public interface AiCodeReviewRepository extends JpaRepository<AiCodeReview, Long> {

    @EntityGraph(attributePaths = {"project", "repository", "pullRequest", "requestedBy"})
    @Query("SELECT r FROM AiCodeReview r WHERE " +
           "(:filterByProjects = false OR r.project.id IN :projectIds) " +
           "AND (:projectId IS NULL OR r.project.id = :projectId) " +
           "AND (:pullRequestId IS NULL OR r.pullRequest.id = :pullRequestId)")
    Page<AiCodeReview> findFiltered(
            @Param("filterByProjects") boolean filterByProjects,
            @Param("projectIds") Collection<Long> projectIds,
            @Param("projectId") Long projectId,
            @Param("pullRequestId") Long pullRequestId,
            Pageable pageable
    );

    @EntityGraph(attributePaths = {"project", "repository", "pullRequest", "requestedBy", "findings", "findings.reviewedBy"})
    Optional<AiCodeReview> findDetailedById(Long id);
}
