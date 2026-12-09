package com.devpulse.dto.response;

import com.devpulse.entity.enums.ReportType;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

public record ReportPreviewResponse(
    String title,
    ReportType reportType,
    Long projectId,
    String projectKey,
    String projectName,
    Long developerId,
    String developerName,
    LocalDate periodStart,
    LocalDate periodEnd,
    String generatedByUsername,
    Instant generatedAt,
    List<MetricCard> summaryMetrics,
    List<ChartBarItem> chartBars,
    List<String> tableHeaders,
    List<List<String>> tableRows,
    boolean truncated,
    int totalRowCount
) {
    public record MetricCard(String label, String value) {}

    public record ChartBarItem(String label, double value, String displayValue) {}
}
