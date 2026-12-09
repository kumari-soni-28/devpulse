package com.devpulse.dto.response;

import com.devpulse.entity.enums.SprintStatus;

import java.time.Instant;
import java.time.LocalDate;

public record SprintResponse(
    Long id,
    Long projectId,
    String projectKey,
    String projectName,
    String name,
    String goal,
    SprintStatus status,
    LocalDate startDate,
    LocalDate endDate,
    Instant startedAt,
    Instant completedAt,
    Long createdById,
    String createdByUsername,
    long totalTasks,
    long completedTasks,
    long remainingTasks,
    long todoTasks,
    long inProgressTasks,
    long blockedTasks,
    long inReviewTasks,
    long totalEstimatedHours,
    long completedEstimatedHours,
    long remainingEstimatedHours,
    double completionPercentage,
    Instant createdAt,
    Instant updatedAt
) {
}
