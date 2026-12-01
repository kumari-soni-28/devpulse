package com.devpulse.dto.response;

import java.time.Instant;

public record IssueHistoryResponse(
    Long id,
    Long issueId,
    Long changedById,
    String changedByUsername,
    String eventType,
    String fieldName,
    String fromValue,
    String toValue,
    String notes,
    Instant createdAt
) {
}
