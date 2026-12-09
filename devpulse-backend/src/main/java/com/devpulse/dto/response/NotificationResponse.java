package com.devpulse.dto.response;

import com.devpulse.entity.enums.NotificationSeverity;
import com.devpulse.entity.enums.NotificationType;

import java.time.Instant;

public record NotificationResponse(
    Long id,
    Long projectId,
    String projectKey,
    NotificationType type,
    NotificationSeverity severity,
    String title,
    String message,
    String entityType,
    Long entityId,
    String actionUrl,
    boolean read,
    Instant readAt,
    boolean dismissed,
    Instant createdAt
) {
}
