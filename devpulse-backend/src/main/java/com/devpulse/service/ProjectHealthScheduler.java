package com.devpulse.service;

import com.devpulse.config.AppProperties;
import com.devpulse.entity.Project;
import com.devpulse.repository.ProjectHealthSnapshotRepository;
import com.devpulse.repository.ProjectRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

/**
 * Periodically captures Project Health Score snapshots while avoiding duplicate snapshots
 * within the configured scheduling period.
 */
@Component
public class ProjectHealthScheduler {

    private static final Logger log = LoggerFactory.getLogger(ProjectHealthScheduler.class);

    private final AppProperties appProperties;
    private final ProjectRepository projectRepository;
    private final ProjectHealthSnapshotRepository snapshotRepository;
    private final ProjectHealthService projectHealthService;

    public ProjectHealthScheduler(
            AppProperties appProperties,
            ProjectRepository projectRepository,
            ProjectHealthSnapshotRepository snapshotRepository,
            ProjectHealthService projectHealthService
    ) {
        this.appProperties = appProperties;
        this.projectRepository = projectRepository;
        this.snapshotRepository = snapshotRepository;
        this.projectHealthService = projectHealthService;
    }

    @Scheduled(fixedDelayString = "${devpulse.health.snapshot-interval-ms:3600000}", initialDelay = 120000)
    public void captureScheduledSnapshots() {
        if (!appProperties.getHealth().isAutoSnapshotEnabled()) {
            return;
        }
        int periodHours = Math.max(1, appProperties.getHealth().getSnapshotPeriodHours());
        Instant periodCutoff = Instant.now().minus(Duration.ofHours(periodHours));

        List<Project> projects = projectRepository.findAll();
        for (Project project : projects) {
            try {
                if (snapshotRepository.existsByProjectIdAndRecordedAtAfter(project.getId(), periodCutoff)) {
                    continue;
                }
                projectHealthService.captureSnapshot(project.getId());
            } catch (Exception ex) {
                log.warn("Scheduled health snapshot failed for project {}: {}", project.getProjectKey(), ex.getMessage());
            }
        }
    }
}
