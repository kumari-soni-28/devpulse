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
    GitHubRateLimitInfo rateLimit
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
            List<GitHubCommitData> commits,
            List<GitHubPullRequestData> pullRequests,
            List<GitHubIssueData> issues,
            GitHubRateLimitInfo rateLimit
    ) {
        this(ownerLogin, defaultBranch, primaryLanguage, description, isPrivate, starsCount, forksCount,
            openIssuesCount, 0, List.of(), commits, pullRequests, issues, rateLimit);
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
        int reviewCommentsCount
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
                Instant githubCreatedAt
        ) {
            this(number, title, description, state, sourceBranch, targetBranch, authorGithubLogin, mergedAt, closedAt,
                githubCreatedAt, 0, 0, 0);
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
            this(number, title, description, state, sourceBranch, targetBranch, authorGithubLogin, mergedAt, closedAt,
                null, 0, 0, 0);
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
