package com.devpulse.dto.response;

import java.util.List;

public record RepositoryDetailsResponse(
    RepositoryResponse repository,
    long totalCommits,
    long totalPullRequests,
    long openPullRequests,
    long mergedPullRequests,
    long trackedIssuesCount,
    List<ContributorStatsResponse> contributors
) {
}
