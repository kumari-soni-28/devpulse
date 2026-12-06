package com.devpulse.repository;

import com.devpulse.entity.CodeQualitySnapshot;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

import java.util.List;
import java.util.Optional;

public interface CodeQualitySnapshotRepository
        extends JpaRepository<CodeQualitySnapshot, Long>, JpaSpecificationExecutor<CodeQualitySnapshot> {

    @EntityGraph(attributePaths = {"project", "repository"})
    List<CodeQualitySnapshot> findAllByOrderByAnalyzedAtAsc();

    @EntityGraph(attributePaths = {"project", "repository"})
    List<CodeQualitySnapshot> findByProjectIdInOrderByAnalyzedAtAsc(List<Long> projectIds);

    @EntityGraph(attributePaths = {"project", "repository"})
    List<CodeQualitySnapshot> findByProjectIdOrderByAnalyzedAtDesc(Long projectId);

    @EntityGraph(attributePaths = {"project", "repository"})
    Optional<CodeQualitySnapshot> findTopByProjectIdOrderByAnalyzedAtDesc(Long projectId);

    @EntityGraph(attributePaths = {"project", "repository"})
    Optional<CodeQualitySnapshot> findTopByRepositoryIdOrderByAnalyzedAtDesc(Long repositoryId);
}
