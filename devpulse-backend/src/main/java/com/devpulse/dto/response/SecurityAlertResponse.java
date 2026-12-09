package com.devpulse.dto.response;

import com.devpulse.entity.enums.SecurityAlertStatus;
import com.devpulse.entity.enums.SecuritySeverity;

import java.time.Instant;

public record SecurityAlertResponse(
    Long id,
    String alertType,
    SecuritySeverity severity,
    SecurityAlertStatus status,
    String sourceIp,
    String targetIdentifier,
    String title,
    String description,
    String evidenceJson,
    int attemptCount,
    Instant detectedAt,
    Long acknowledgedById,
    Instant acknowledgedAt
) {
}
