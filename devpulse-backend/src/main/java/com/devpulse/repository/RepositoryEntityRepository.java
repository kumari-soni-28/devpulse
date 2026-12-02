package com.devpulse.repository;

import com.devpulse.entity.Repository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.lang.Nullable;

import java.util.List;

public interface RepositoryEntityRepository extends JpaRepository<Repository, Long>, JpaSpecificationExecutor<Repository> {
    @Override
    @EntityGraph(attributePaths = {"project"})
    Page<Repository> findAll(@Nullable Specification<Repository> spec, Pageable pageable);

    boolean existsByRepoUrlIgnoreCase(String repoUrl);
    boolean existsByProjectIdAndFullNameIgnoreCase(Long projectId, String fullName);
    List<Repository> findByProjectId(Long projectId);
    List<Repository> findByAutoSyncEnabledTrue();

    @Query("SELECT COUNT(r) FROM Repository r WHERE (:projectId IS NULL OR r.project.id = :projectId)")
    long countByOptionalProjectId(@Param("projectId") Long projectId);

    @Query("SELECT r.project.id, COUNT(r) FROM Repository r WHERE r.project.id IN :projectIds GROUP BY r.project.id")
    List<Object[]> countGroupedByProjectIds(@Param("projectIds") List<Long> projectIds);

    @Query("SELECT LOWER(r.fullName) FROM Repository r")
    List<String> findAllFullNamesLowerCase();
}
