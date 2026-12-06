package com.devpulse.integration;

import com.devpulse.config.AppProperties;
import com.devpulse.entity.AnalysisIntegration;
import com.devpulse.repository.AnalysisIntegrationRepository;
import com.devpulse.service.CodeQualityService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
public class SonarSyncScheduler {

    private static final Logger log = LoggerFactory.getLogger(SonarSyncScheduler.class);

    private final AnalysisIntegrationRepository integrationRepository;
    private final CodeQualityService codeQualityService;
    private final AppProperties appProperties;

    public SonarSyncScheduler(
            AnalysisIntegrationRepository integrationRepository,
            CodeQualityService codeQualityService,
            AppProperties appProperties
    ) {
        this.integrationRepository = integrationRepository;
        this.codeQualityService = codeQualityService;
        this.appProperties = appProperties;
    }

    @Scheduled(fixedDelayString = "${devpulse.sonarqube.sync-interval-ms:1800000}", initialDelayString = "120000")
    public void scheduledSonarSync() {
        if (!appProperties.getSonarqube().isAutoSyncEnabled()) {
            return;
        }
        List<AnalysisIntegration> activeIntegrations = integrationRepository.findByEnabledTrueAndAutoSyncEnabledTrue();
        for (AnalysisIntegration integration : activeIntegrations) {
            try {
                codeQualityService.syncSonarQubeScheduled(integration);
            } catch (RuntimeException ex) {
                log.warn("Scheduled SonarQube sync failed for project {}: {}",
                    integration.getProject().getProjectKey(), ex.getMessage());
            }
        }
    }
}
