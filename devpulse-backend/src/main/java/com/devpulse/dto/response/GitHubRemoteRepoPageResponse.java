package com.devpulse.dto.response;

import java.util.List;

public record GitHubRemoteRepoPageResponse(
    List<GitHubRemoteRepoItem> items,
    int page,
    int perPage,
    boolean hasNextPage,
    GitHubConnectionStatusResponse.GitHubRateLimitResponse rateLimit
) {
    public record GitHubRemoteRepoItem(
        long githubId,
        String name,
        String fullName,
        String ownerLogin,
        String htmlUrl,
        String defaultBranch,
        String primaryLanguage,
        String description,
        boolean isPrivate,
        int starsCount,
        int forksCount,
        int openIssuesCount,
        boolean alreadyImported
    ) {
    }
}
