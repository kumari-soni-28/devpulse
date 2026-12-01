package com.devpulse.dto.response;

import com.devpulse.entity.enums.Priority;
import com.devpulse.entity.enums.TaskStatus;

import java.time.Instant;
import java.time.LocalDate;

public record TaskResponse(
    Long id,
    Long projectId,
    String projectKey,
    Long issueId,
    String issueKey,
    Long createdById,
    String createdByUsername,
    Long assigneeId,
    String assigneeUsername,
    String title,
    String description,
    TaskStatus status,
    Priority priority,
    Integer estimatedHours,
    Integer loggedHours,
    LocalDate dueDate,
    boolean overdue,
    Instant completedAt,
    Instant createdAt,
    Instant updatedAt
) {
}
