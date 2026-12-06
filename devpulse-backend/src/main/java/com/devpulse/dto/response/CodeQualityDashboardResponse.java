package com.devpulse.dto.response;

import com.devpulse.entity.enums.QualityGateStatus;

import java.time.Instant;
import java.util.List;
import java.util.Map;

public record CodeQualityDashboardResponse(
    boolean hasAnalysisData,
    Double overallQualityScore,
    Integer totalCodeIssues,
    Integer bugsCount,
    Integer vulnerabilitiesCount,
    Integer codeSmellsCount,
    Double duplicationPercentage,
    Integer duplicatedLines,
    String maintainabilityRating,
    String reliabilityRating,
    String securityRating,
    Integer technicalDebtMinutes,
    boolean technicalDebtEstimated,
    Double testCoveragePercentage,
    QualityGateStatus qualityGateStatus,
    Instant lastAnalyzedAt,
    String analysisSourceSummary,
    Map<String, String> metricSources,
    List<String> availableLanguages,
    List<RepositoryComparisonItem> repositoryComparison,
    List<QualityTrendPoint> trendSeries,
    List<SeverityDistributionItem> severityDistribution,
    List<ResolvedComparisonItem> resolvedVsUnresolved,
    List<SnapshotSummaryItem> recentSnapshots
) {
    public record QualityTrendPoint(
        String period,
        Double qualityScore,
        int bugs,
        int vulnerabilities,
        int codeSmells,
        Integer technicalDebtMinutes,
        Double duplicationPercentage,
        int snapshotsCount
    ) {
    }

    public record RepositoryComparisonItem(
        Long repositoryId,
        String repositoryName,
        String projectName,
        String language,
        Double qualityScore,
        QualityGateStatus qualityGateStatus,
        int totalIssues,
        int bugs,
        int vulnerabilities,
        int codeSmells,
        Double duplicationPercentage,
        Double testCoveragePercentage,
        Integer technicalDebtMinutes,
        String maintainabilityRating,
        String sourceTool,
        Instant analyzedAt
    ) {
    }

    public record SeverityDistributionItem(
        String severity,
        long count
    ) {
    }

    public record ResolvedComparisonItem(
        String status,
        long count
    ) {
    }

    public record SnapshotSummaryItem(
        Long id,
        Long projectId,
        String projectName,
        Long repositoryId,
        String repositoryName,
        String sourceTool,
        String programmingLanguage,
        String analysisStatus,
        Double qualityScore,
        QualityGateStatus qualityGateStatus,
        Integer totalIssues,
        Integer technicalDebtMinutes,
        Double testCoveragePercentage,
        Instant analyzedAt
    ) {
    }
}
