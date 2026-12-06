package com.devpulse.repository;

import com.devpulse.entity.QualityGateConfiguration;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface QualityGateConfigurationRepository extends JpaRepository<QualityGateConfiguration, Long> {
    @EntityGraph(attributePaths = {"project", "updatedBy"})
    Optional<QualityGateConfiguration> findByProjectId(Long projectId);
}
