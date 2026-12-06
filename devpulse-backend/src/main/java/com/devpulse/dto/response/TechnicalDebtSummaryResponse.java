package com.devpulse.dto.response;

import java.util.List;

public record TechnicalDebtSummaryResponse(
    boolean hasData,
    int totalDebtMinutes,
    int outstandingDebtMinutes,
    int resolvedDebtMinutes,
    long totalRecordsCount,
    long unresolvedCodeSmellsCount,
    long maintainabilityIssuesCount,
    long estimatedRecordsCount,
    long exactRecordsCount,
    List<RepositoryDebtItem> debtByRepository,
    List<LanguageDebtItem> debtByLanguage,
    List<SeverityDebtItem> debtBySeverity,
    List<DebtTrendPoint> debtTrends
) {
    public record RepositoryDebtItem(
        Long repositoryId,
        String repositoryName,
        String projectName,
        int outstandingMinutes,
        int resolvedMinutes,
        long openItems
    ) {
    }

    public record LanguageDebtItem(
        String language,
        int outstandingMinutes,
        int resolvedMinutes,
        long itemsCount
    ) {
    }

    public record SeverityDebtItem(
        String severity,
        int outstandingMinutes,
        long openItems
    ) {
    }

    public record DebtTrendPoint(
        String period,
        int outstandingMinutes,
        int resolvedMinutes,
        long snapshotCount
    ) {
    }
}
