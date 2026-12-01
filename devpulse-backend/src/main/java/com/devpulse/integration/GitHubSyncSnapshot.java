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
    List<GitHubCommitData> commits,
    List<GitHubPullRequestData> pullRequests,
    List<GitHubIssueData> issues,
    GitHubRateLimitInfo rateLimit
) {
    public record GitHubCommitData(
        String sha,
        String message,
        String authorName,
        String authorEmail,
        String authorGithubLogin,
        Instant committedAt
    ) {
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
        Instant closedAt
    ) {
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
