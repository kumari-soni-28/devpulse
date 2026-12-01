package com.devpulse.dto.response;

import java.time.Instant;
import java.util.List;

public record DeveloperAnalyticsResponse(
    int windowDays,
    double avgIssueResolutionHours,
    List<DeveloperMetric> developers,
    List<CommitTrendPoint> commitTrend,
    List<WeeklyCommitMetric> weeklyCommits,
    List<MonthlyCommitMetric> monthlyCommits,
    List<PrMergeTrendPoint> prMergeTrends,
    List<IssueResolutionTrendPoint> issueResolutionTrends,
    List<ProjectComparisonPoint> projectComparison,
    List<RepositoryActivityPoint> repositoryActivityHistory,
    List<ActivityLogResponse> teamActivity
) {
    public record DeveloperMetric(
        Long userId,
        String username,
        String fullName,
        String jobTitle,
        String githubUsername,
        long commitsCount,
        long linesAdded,
        long linesDeleted,
        long pullRequestsOpened,
        long pullRequestsMerged,
        double prMergeRatePercent,
        long issuesAssigned,
        long issuesResolved,
        double avgResolutionHours,
        long tasksAssigned,
        long tasksCompleted,
        double onTimeTaskRatePercent,
        int productivityScore
    ) {}

    public record CommitTrendPoint(String date, long commits, long pullRequests, long resolvedIssues) {}
    public record WeeklyCommitMetric(String week, long commits) {}
    public record MonthlyCommitMetric(String month, long commits, long pullRequests) {}
    public record PrMergeTrendPoint(String period, long opened, long merged, long closed) {}
    public record IssueResolutionTrendPoint(String period, long opened, long resolved, double avgResolutionHours) {}
    public record ProjectComparisonPoint(
        Long projectId,
        String projectKey,
        String projectName,
        int completionPercent,
        int healthScore,
        long totalCommits,
        long openIssues,
        long resolvedIssues
    ) {}
    public record RepositoryActivityPoint(
        Long repositoryId,
        String fullName,
        String projectKey,
        String primaryLanguage,
        String syncStatus,
        long commitsCount,
        long pullRequestsCount,
        long mergedPrCount,
        long issuesCount,
        int starsCount,
        Instant lastSyncedAt
    ) {}
}
