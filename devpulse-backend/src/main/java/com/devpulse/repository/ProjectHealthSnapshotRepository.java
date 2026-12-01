package com.devpulse.repository;

import com.devpulse.entity.ProjectHealthSnapshot;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.util.List;

public interface ProjectHealthSnapshotRepository extends JpaRepository<ProjectHealthSnapshot, Long> {
    List<ProjectHealthSnapshot> findByProjectIdOrderByRecordedAtAsc(Long projectId);
    boolean existsByProjectIdAndRecordedAtAfter(Long projectId, Instant cutoff);
}
