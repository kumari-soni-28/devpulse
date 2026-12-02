package com.devpulse.repository;

import com.devpulse.entity.Project;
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
import java.util.Optional;

public interface ProjectRepository extends JpaRepository<Project, Long>, JpaSpecificationExecutor<Project> {
    @Override
    @EntityGraph(attributePaths = {"owner"})
    Page<Project> findAll(@Nullable Specification<Project> spec, Pageable pageable);

    Optional<Project> findByProjectKeyIgnoreCase(String projectKey);
    boolean existsByProjectKeyIgnoreCase(String projectKey);

    @Query("SELECT p.id FROM Project p WHERE p.owner.id = :ownerId")
    List<Long> findProjectIdsByOwnerId(@Param("ownerId") Long ownerId);
}
