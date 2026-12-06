package com.devpulse.dto.response;

import com.devpulse.entity.enums.AnalysisProvider;
import com.devpulse.entity.enums.AnalysisSyncStatus;

import java.time.Instant;

public record AnalysisIntegrationResponse(
    Long id,
    Long projectId,
    String projectName,
    AnalysisProvider provider,
    String serverUrl,
    String projectKey,
    String organization,
    String branchName,
    boolean hasToken,
    String tokenSource,
    boolean environmentConfigured,
    boolean autoSyncEnabled,
    boolean enabled,
    AnalysisSyncStatus lastSyncStatus,
    String lastSyncError,
    Instant lastSyncedAt,
    Instant lastSuccessfulAnalysisAt
) {
}
