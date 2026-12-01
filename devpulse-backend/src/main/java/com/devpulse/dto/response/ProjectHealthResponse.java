package com.devpulse.dto.response;

import java.time.Instant;
import java.util.List;

public record ProjectHealthResponse(
    Long projectId,
    String projectKey,
    String projectName,
    int score,
    String healthStatus,
    boolean insufficientData,
    String summaryExplanation,
    List<String> recommendations,
    List<MetricContribution> contributions,
    List<HealthHistoryPoint> history,
    Instant evaluatedAt
) {
    public record MetricContribution(
        String key,
        String label,
        String rawValue,
        Double normalizedScore,
        int weightPercent,
        double weightedContribution,
        boolean dataAvailable,
        String explanation
    ) {}

    public record HealthHistoryPoint(
        Long id,
        int score,
        String healthStatus,
        Double issueResolutionScore,
        Double prActivityScore,
        Double staleIssueScore,
        Double repoActivityScore,
        Double taskCompletionScore,
        Double overdueTaskScore,
        String explanation,
        Instant recordedAt
    ) {}
}
