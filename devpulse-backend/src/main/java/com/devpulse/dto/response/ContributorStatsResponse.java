package com.devpulse.dto.response;

import java.util.List;

public record ContributorStatsResponse(
    String authorName,
    String authorEmail,
    Long userId,
    String username,
    long commitCount,
    long pullRequestCount,
    long mergedPullRequestCount,
    long linesAdded,
    long linesDeleted
) {
}
