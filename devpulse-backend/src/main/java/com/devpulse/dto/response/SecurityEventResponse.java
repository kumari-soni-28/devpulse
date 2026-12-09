package com.devpulse.dto.response;

import com.devpulse.entity.enums.SecurityEventType;
import com.devpulse.entity.enums.SecuritySeverity;

import java.time.Instant;

public record SecurityEventResponse(
    Long id,
    SecurityEventType eventType,
    SecuritySeverity severity,
    Long actorUserId,
    String actorUsername,
    String sourceIp,
    String targetResource,
    String outcome,
    String summary,
    String metadataJson,
    Instant occurredAt
) {
}
