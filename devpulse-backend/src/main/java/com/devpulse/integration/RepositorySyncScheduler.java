package com.devpulse.integration;

import com.devpulse.config.AppProperties;
import com.devpulse.entity.Repository;
import com.devpulse.repository.RepositoryEntityRepository;
import com.devpulse.service.RepositoryService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.List;

/**
 * Periodically synchronizes repositories configured for automatic GitHub sync,
 * skipping repositories with active sync locks or rate-limit cooldowns.
 */
@Component
public class RepositorySyncScheduler {

    private static final Logger log = LoggerFactory.getLogger(RepositorySyncScheduler.class);

    private final AppProperties appProperties;
    private final RepositoryEntityRepository repositoryEntityRepository;
    private final RepositoryService repositoryService;

    public RepositorySyncScheduler(
            AppProperties appProperties,
            RepositoryEntityRepository repositoryEntityRepository,
            RepositoryService repositoryService
    ) {
        this.appProperties = appProperties;
        this.repositoryEntityRepository = repositoryEntityRepository;
        this.repositoryService = repositoryService;
    }

    @Scheduled(fixedDelayString = "${devpulse.github.sync-interval-ms:900000}", initialDelay = 60000)
    public void syncEnabledRepositories() {
        if (!appProperties.getGithub().isAutoSyncEnabled()) {
            return;
        }
        List<Repository> repos = repositoryEntityRepository.findScheduledSyncCandidates(Instant.now());
        for (Repository repo : repos) {
            try {
                repositoryService.syncRepositoryScheduled(repo.getId());
            } catch (Exception ex) {
                log.warn("Scheduled GitHub sync failed for {}: {}", repo.getFullName(), ex.getMessage());
            }
        }
    }
}
