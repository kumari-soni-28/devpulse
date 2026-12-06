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
    List<ActivityLogResponse> teamActivity,
    PrCycleTimeAnalytics prCycleTimeAnalytics,
    PrReviewStatistics prReviewStatistics,
    List<ProductivityTrendPoint> weeklyProductivityTrends,
    List<ProductivityTrendPoint> monthlyProductivityTrends
) {
    public DeveloperAnalyticsResponse(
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
        this(windowDays, avgIssueResolutionHours, developers, commitTrend, weeklyCommits, monthlyCommits,
            prMergeTrends, issueResolutionTrends, projectComparison, repositoryActivityHistory, teamActivity,
            null, null, List.of(), List.of());
    }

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
        int productivityScore,
        long prReviewComments,
        double avgPrCycleTimeHours
    ) {
        public DeveloperMetric(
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
        ) {
            this(userId, username, fullName, jobTitle, githubUsername, commitsCount, linesAdded, linesDeleted,
                pullRequestsOpened, pullRequestsMerged, prMergeRatePercent, issuesAssigned, issuesResolved,
                avgResolutionHours, tasksAssigned, tasksCompleted, onTimeTaskRatePercent, productivityScore, 0L, 0.0);
        }
    }

    public record CommitTrendPoint(String date, long commits, long pullRequests, long resolvedIssues) {}
    public record WeeklyCommitMetric(String week, long commits, long additions, long deletions) {
        public WeeklyCommitMetric(String week, long commits) {
            this(week, commits, 0L, 0L);
        }
    }
    public record MonthlyCommitMetric(String month, long commits, long pullRequests, long additions, long deletions) {
        public MonthlyCommitMetric(String month, long commits, long pullRequests) {
            this(month, commits, pullRequests, 0L, 0L);
        }
    }
    public record PrMergeTrendPoint(String period, long opened, long merged, long closed) {}
    public record IssueResolutionTrendPoint(String period, long opened, long resolved, double avgResolutionHours) {}
    public record PrCycleTimeAnalytics(
        long mergedPrCount,
        double avgCycleTimeHours,
        double medianCycleTimeHours,
        double minCycleTimeHours,
        double maxCycleTimeHours,
        double openPrAvgAgeHours,
        List<WeeklyCycleTimePoint> weeklyTrend
    ) {}
    public record WeeklyCycleTimePoint(String period, long mergedCount, double avgCycleTimeHours) {}
    public record PrReviewStatistics(
        long totalPrs,
        long mergedPrs,
        long openPrs,
        long closedUnmergedPrs,
        long reviewedPrsCount,
        double reviewedPrRatePercent,
        long totalReviewComments,
        double avgReviewCommentsPerPr,
        long totalAdditions,
        long totalDeletions,
        double avgDiffLinesPerPr
    ) {}
    public record ProductivityTrendPoint(
        String period,
        long commits,
        long additions,
        long deletions,
        long pullRequestsMerged,
        long issuesResolved,
        long tasksCompleted,
        int productivityScore
    ) {}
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
