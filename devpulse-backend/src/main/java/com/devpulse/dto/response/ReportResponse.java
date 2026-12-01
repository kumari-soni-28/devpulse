package com.devpulse.dto.response;

import com.devpulse.entity.enums.ReportType;

import java.time.Instant;
import java.time.LocalDate;

public record ReportResponse(
    Long id,
    Long projectId,
    String projectKey,
    Long generatedById,
    String generatedByUsername,
    String title,
    ReportType reportType,
    LocalDate periodStart,
    LocalDate periodEnd,
    int totalCommits,
    int totalPullRequests,
    int mergedPullRequests,
    int openIssuesCount,
    int resolvedIssuesCount,
    int completedTasksCount,
    int overdueTasksCount,
    String summaryJson,
    Instant generatedAt
) {
}
