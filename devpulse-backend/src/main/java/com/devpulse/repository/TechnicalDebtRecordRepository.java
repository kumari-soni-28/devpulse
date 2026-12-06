package com.devpulse.repository;

import com.devpulse.entity.TechnicalDebtRecord;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.lang.Nullable;

import java.util.List;
import java.util.Optional;

public interface TechnicalDebtRecordRepository
        extends JpaRepository<TechnicalDebtRecord, Long>, JpaSpecificationExecutor<TechnicalDebtRecord> {

    @Override
    @EntityGraph(attributePaths = {"project", "repository", "codeIssue", "assignee", "createdBy"})
    Page<TechnicalDebtRecord> findAll(@Nullable Specification<TechnicalDebtRecord> spec, Pageable pageable);

    @Override
    @EntityGraph(attributePaths = {"project", "repository", "codeIssue", "assignee", "createdBy"})
    List<TechnicalDebtRecord> findAll(@Nullable Specification<TechnicalDebtRecord> spec);

    @EntityGraph(attributePaths = {"project", "repository", "codeIssue", "assignee", "createdBy"})
    Optional<TechnicalDebtRecord> findWithDetailsById(Long id);

    @EntityGraph(attributePaths = {"project", "repository"})
    List<TechnicalDebtRecord> findByProjectIdIn(List<Long> projectIds);

    Optional<TechnicalDebtRecord> findByCodeIssueId(Long codeIssueId);
}
