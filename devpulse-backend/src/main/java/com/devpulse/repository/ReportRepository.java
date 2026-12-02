package com.devpulse.repository;

import com.devpulse.entity.Report;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ReportRepository extends JpaRepository<Report, Long> {
    @EntityGraph(attributePaths = {"project", "generatedBy"})
    Page<Report> findByProjectId(Long projectId, Pageable pageable);
}
