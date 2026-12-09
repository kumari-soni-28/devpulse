package com.devpulse.dto.response;

import java.util.List;

public record SecurityOverviewResponse(
    long totalEventsLast24h,
    long failedLoginsLast24h,
    long successfulLoginsLast24h,
    long openAlertsCount,
    long highSeverityLast24h,
    long adminAndConfigChangesLast7d,
    int failedLoginAlertThreshold,
    long failedLoginWindowSeconds,
    int retentionDays,
    List<DailySecurityTrendPoint> trendSeries,
    List<SecurityAlertResponse> openAlerts
) {
    public record DailySecurityTrendPoint(
        String date,
        long successfulLogins,
        long failedLogins,
        long suspiciousOrBlocked,
        long adminOrConfigChanges
    ) {}
}
