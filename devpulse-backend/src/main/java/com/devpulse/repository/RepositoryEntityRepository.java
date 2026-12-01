package com.devpulse.repository;

import com.devpulse.entity.Repository;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

import java.util.List;

public interface RepositoryEntityRepository extends JpaRepository<Repository, Long>, JpaSpecificationExecutor<Repository> {
    boolean existsByRepoUrlIgnoreCase(String repoUrl);
    boolean existsByProjectIdAndFullNameIgnoreCase(Long projectId, String fullName);
    List<Repository> findByProjectId(Long projectId);
    List<Repository> findByAutoSyncEnabledTrue();
}
