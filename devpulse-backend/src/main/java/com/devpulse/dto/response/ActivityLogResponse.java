package com.devpulse.dto.response;

import java.time.Instant;

public record ActivityLogResponse(
    Long id,
    Long projectId,
    Long userId,
    String username,
    String entityType,
    Long entityId,
    String action,
    String description,
    String metadataJson,
    Instant createdAt
) {
}
