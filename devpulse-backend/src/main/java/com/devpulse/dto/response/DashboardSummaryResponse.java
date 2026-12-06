package com.devpulse.dto.response;

import java.util.List;

public record DashboardSummaryResponse(
    long totalProjects,
    long totalRepositories,
    long totalCommits,
    long openPullRequests,
    long mergedPullRequests,
    long openIssues,
    long resolvedIssues,
    long totalTasks,
    long completedTasks,
    long overdueTasks,
    int projectHealthScore,
    List<WeeklyCommitPoint> weeklyCommits,
    List<MonthlyActivityPoint> monthlyRepoActivity,
    List<IssueTrendPoint> issueResolutionTrend,
    List<DeveloperComparisonPoint> developerComparison,
    List<ProjectProgressPoint> projectProgress,
    List<ActivityLogResponse> recentActivity,
    double avgPrCycleTimeHours,
    double avgPrReviewComments,
    double reviewedPrRatePercent
) {
    public DashboardSummaryResponse(
            long totalProjects,
            long totalRepositories,
            long totalCommits,
            long openPullRequests,
            long mergedPullRequests,
            long openIssues,
            long resolvedIssues,
            long totalTasks,
            long completedTasks,
            long overdueTasks,
            int projectHealthScore,
            List<WeeklyCommitPoint> weeklyCommits,
            List<MonthlyActivityPoint> monthlyRepoActivity,
            List<IssueTrendPoint> issueResolutionTrend,
            List<DeveloperComparisonPoint> developerComparison,
            List<ProjectProgressPoint> projectProgress,
            List<ActivityLogResponse> recentActivity
    ) {
        this(totalProjects, totalRepositories, totalCommits, openPullRequests, mergedPullRequests,
            openIssues, resolvedIssues, totalTasks, completedTasks, overdueTasks, projectHealthScore,
            weeklyCommits, monthlyRepoActivity, issueResolutionTrend, developerComparison, projectProgress,
            recentActivity, 0.0, 0.0, 0.0);
    }
    public record WeeklyCommitPoint(String week, long commits, long additions, long deletions) {}
    public record MonthlyActivityPoint(String month, long commits, long pullRequests, long issuesResolved) {}
    public record IssueTrendPoint(String period, long opened, long resolved) {}
    public record DeveloperComparisonPoint(
        Long userId,
        String username,
        String fullName,
        long commits,
        long pullRequestsMerged,
        long issuesResolved,
        long tasksCompleted,
        int productivityScore
    ) {}
    public record ProjectProgressPoint(
        Long projectId,
        String projectKey,
        String name,
        String status,
        long totalTasks,
        long completedTasks,
        long openIssues,
        long resolvedIssues,
        int completionPercent,
        int healthScore
    ) {}
}
