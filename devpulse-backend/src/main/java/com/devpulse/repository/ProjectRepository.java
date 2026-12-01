package com.devpulse.repository;

import com.devpulse.entity.Project;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

import java.util.Optional;

public interface ProjectRepository extends JpaRepository<Project, Long>, JpaSpecificationExecutor<Project> {
    Optional<Project> findByProjectKeyIgnoreCase(String projectKey);
    boolean existsByProjectKeyIgnoreCase(String projectKey);
}
