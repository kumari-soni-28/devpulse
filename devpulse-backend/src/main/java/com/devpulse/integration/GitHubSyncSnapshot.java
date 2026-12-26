package com.devpulse.integration;

import com.devpulse.entity.enums.IssueStatus;
import com.devpulse.entity.enums.PullRequestState;

import java.time.Instant;
import java.util.List;

public record GitHubSyncSnapshot(
    String ownerLogin,
    String defaultBranch,
    String primaryLanguage,
    String description,
    boolean isPrivate,
    int starsCount,
    int forksCount,
    int openIssuesCount,
    int branchesCount,
    List<String> branchNames,
    List<GitHubCommitData> commits,
    List<GitHubPullRequestData> pullRequests,
    List<GitHubIssueData> issues,
    GitHubRateLimitInfo rateLimit,
    StageSyncOutcome stageOutcome
) {
    public GitHubSyncSnapshot(
            String ownerLogin,
            String defaultBranch,
            String primaryLanguage,
            String description,
            boolean isPrivate,
            int starsCount,
            int forksCount,
            int openIssuesCount,
            int branchesCount,
            List<String> branchNames,
            List<GitHubCommitData> commits,
            List<GitHubPullRequestData> pullRequests,
            List<GitHubIssueData> issues,
            GitHubRateLimitInfo rateLimit
    ) {
        this(
            ownerLogin, defaultBranch, primaryLanguage, description, isPrivate, starsCount, forksCount,
            openIssuesCount, branchesCount, branchNames, commits, pullRequests, issues, rateLimit,
            StageSyncOutcome.allSucceeded(commits, pullRequests)
        );
    }

    public GitHubSyncSnapshot(
            String ownerLogin,
            String defaultBranch,
            String primaryLanguage,
            String description,
            boolean isPrivate,
            int starsCount,
            int forksCount,
            int openIssuesCount,
            List<GitHubCommitData> commits,
            List<GitHubPullRequestData> pullRequests,
            List<GitHubIssueData> issues,
            GitHubRateLimitInfo rateLimit
    ) {
        this(
            ownerLogin, defaultBranch, primaryLanguage, description, isPrivate, starsCount, forksCount,
            openIssuesCount, 0, List.of(), commits, pullRequests, issues, rateLimit,
            StageSyncOutcome.allSucceeded(commits, pullRequests)
        );
    }

    public record StageSyncOutcome(
        boolean metadataSucceeded,
        boolean branchesSucceeded,
        boolean commitsSucceeded,
        boolean pullRequestsSucceeded,
        boolean issuesSucceeded,
        Instant maxCommitAt,
        Instant maxPrUpdatedAt,
        Instant maxIssueUpdatedAt
    ) {
        public static StageSyncOutcome allSucceeded(
                List<GitHubCommitData> commits,
                List<GitHubPullRequestData> pullRequests
        ) {
            Instant maxCommit = commits == null ? null : commits.stream()
                .map(GitHubCommitData::committedAt)
                .filter(java.util.Objects::nonNull)
                .max(Instant::compareTo)
                .orElse(null);
            Instant maxPr = pullRequests == null ? null : pullRequests.stream()
                .map(GitHubPullRequestData::effectiveCursorTimestamp)
                .filter(java.util.Objects::nonNull)
                .max(Instant::compareTo)
                .orElse(null);
            return new StageSyncOutcome(true, true, true, true, true, maxCommit, maxPr, null);
        }
    }

    public record GitHubCommitData(
        String sha,
        String message,
        String authorName,
        String authorEmail,
        String authorGithubLogin,
        Instant committedAt,
        int additions,
        int deletions,
        int changedFiles
    ) {
        public GitHubCommitData(
                String sha,
                String message,
                String authorName,
                String authorEmail,
                String authorGithubLogin,
                Instant committedAt
        ) {
            this(sha, message, authorName, authorEmail, authorGithubLogin, committedAt, 0, 0, 0);
        }
    }

    public record GitHubPullRequestData(
        int number,
        String title,
        String description,
        PullRequestState state,
        String sourceBranch,
        String targetBranch,
        String authorGithubLogin,
        Instant mergedAt,
        Instant closedAt,
        Instant githubCreatedAt,
        int additions,
        int deletions,
        int reviewCommentsCount,
        Instant githubUpdatedAt
    ) {
        public GitHubPullRequestData(
                int number,
                String title,
                String description,
                PullRequestState state,
                String sourceBranch,
                String targetBranch,
                String authorGithubLogin,
                Instant mergedAt,
                Instant closedAt,
                Instant githubCreatedAt,
                int additions,
                int deletions,
                int reviewCommentsCount
        ) {
            this(number, title, description, state, sourceBranch, targetBranch, authorGithubLogin,
                mergedAt, closedAt, githubCreatedAt, additions, deletions, reviewCommentsCount, null);
        }

        public GitHubPullRequestData(
                int number,
                String title,
                String description,
                PullRequestState state,
                String sourceBranch,
                String targetBranch,
                String authorGithubLogin,
                Instant mergedAt,
                Instant closedAt,
                Instant githubCreatedAt
        ) {
            this(number, title, description, state, sourceBranch, targetBranch, authorGithubLogin,
                mergedAt, closedAt, githubCreatedAt, 0, 0, 0, null);
        }

        public GitHubPullRequestData(
                int number,
                String title,
                String description,
                PullRequestState state,
                String sourceBranch,
                String targetBranch,
                String authorGithubLogin,
                Instant mergedAt,
                Instant closedAt
        ) {
            this(number, title, description, state, sourceBranch, targetBranch, authorGithubLogin,
                mergedAt, closedAt, null, 0, 0, 0, null);
        }

        public Instant effectiveCursorTimestamp() {
            if (githubUpdatedAt != null) return githubUpdatedAt;
            if (mergedAt != null) return mergedAt;
            if (closedAt != null) return closedAt;
            return githubCreatedAt;
        }
    }

    public record GitHubIssueData(
        int number,
        String title,
        String description,
        IssueStatus status,
        String htmlUrl,
        String authorGithubLogin,
        String assigneeGithubLogin,
        List<String> labels,
        Instant closedAt
    ) {
    }

    public record GitHubRateLimitInfo(
        int limit,
        int remaining,
        Instant resetAt
    ) {
    }
}
