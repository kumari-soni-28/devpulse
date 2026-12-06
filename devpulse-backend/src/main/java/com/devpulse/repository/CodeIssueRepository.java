package com.devpulse.repository;

import com.devpulse.entity.CodeIssue;
import com.devpulse.entity.enums.AnalysisProvider;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.lang.Nullable;

import java.util.List;
import java.util.Optional;

public interface CodeIssueRepository
        extends JpaRepository<CodeIssue, Long>, JpaSpecificationExecutor<CodeIssue> {

    @Override
    @EntityGraph(attributePaths = {"project", "repository", "assignee", "resolvedBy"})
    Page<CodeIssue> findAll(@Nullable Specification<CodeIssue> spec, Pageable pageable);

    @Override
    @EntityGraph(attributePaths = {"project", "repository", "assignee", "resolvedBy"})
    List<CodeIssue> findAll(@Nullable Specification<CodeIssue> spec);

    @EntityGraph(attributePaths = {"project", "repository", "assignee", "resolvedBy"})
    Optional<CodeIssue> findWithDetailsById(Long id);

    Optional<CodeIssue> findByProjectIdAndDetectionSourceAndExternalIssueKey(
            Long projectId,
            AnalysisProvider detectionSource,
            String externalIssueKey
    );

    List<CodeIssue> findByProjectIdIn(List<Long> projectIds);
}
