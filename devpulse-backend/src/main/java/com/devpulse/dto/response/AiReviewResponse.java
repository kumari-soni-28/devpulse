package com.devpulse.dto.response;

import com.devpulse.entity.enums.AiReviewStatus;

import java.time.Instant;
import java.util.List;

public record AiReviewResponse(
    Long id,
    Long projectId,
    String projectKey,
    Long repositoryId,
    String repositoryFullName,
    Long pullRequestId,
    Integer prNumber,
    String prTitle,
    Long requestedById,
    String requestedByUsername,
    String provider,
    String model,
    AiReviewStatus status,
    String advisoryNotice,
    String summary,
    int filesAnalyzed,
    int findingsCount,
    int criticalCount,
    int highCount,
    int mediumCount,
    int lowCount,
    int secretsRedacted,
    boolean diffTruncated,
    String errorMessage,
    Instant createdAt,
    List<AiReviewFindingResponse> findings
) {
}
