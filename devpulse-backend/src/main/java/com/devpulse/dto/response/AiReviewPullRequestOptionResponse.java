package com.devpulse.dto.response;

import com.devpulse.entity.enums.PullRequestState;

import java.time.Instant;

public record AiReviewPullRequestOptionResponse(
    Long id,
    Long projectId,
    String projectKey,
    Long repositoryId,
    String repositoryFullName,
    Integer prNumber,
    String title,
    PullRequestState state,
    String sourceBranch,
    String targetBranch,
    int additions,
    int deletions,
    String authorUsername,
    Instant createdAt
) {
}
