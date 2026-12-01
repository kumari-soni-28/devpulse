package com.devpulse.dto.response;

import java.time.Instant;

public record CommitResponse(
    Long id,
    Long repositoryId,
    String commitSha,
    String message,
    String authorName,
    String authorEmail,
    Long authorUserId,
    String branchName,
    int additions,
    int deletions,
    int changedFiles,
    Instant committedAt
) {
}
