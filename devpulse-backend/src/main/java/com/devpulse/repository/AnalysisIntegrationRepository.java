package com.devpulse.repository;

import com.devpulse.entity.AnalysisIntegration;
import com.devpulse.entity.enums.AnalysisProvider;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface AnalysisIntegrationRepository extends JpaRepository<AnalysisIntegration, Long> {
    @EntityGraph(attributePaths = {"project"})
    Optional<AnalysisIntegration> findByProjectIdAndProvider(Long projectId, AnalysisProvider provider);

    @EntityGraph(attributePaths = {"project"})
    List<AnalysisIntegration> findByProjectId(Long projectId);

    @EntityGraph(attributePaths = {"project"})
    List<AnalysisIntegration> findByEnabledTrueAndAutoSyncEnabledTrue();
}
