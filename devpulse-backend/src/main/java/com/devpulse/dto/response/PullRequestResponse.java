package com.devpulse.dto.response;

import com.devpulse.entity.enums.PullRequestState;

import java.time.Instant;

public record PullRequestResponse(
    Long id,
    Long repositoryId,
    Integer prNumber,
    String title,
    String description,
    PullRequestState state,
    String sourceBranch,
    String targetBranch,
    Long authorUserId,
    String authorUsername,
    int additions,
    int deletions,
    int reviewCommentsCount,
    Instant mergedAt,
    Instant closedAt,
    Instant githubCreatedAt,
    Instant createdAt
) {
}
