package com.devpulse.dto.response;

import com.devpulse.entity.enums.ProjectStatus;

import java.time.Instant;
import java.time.LocalDate;

public record ProjectResponse(
    Long id,
    String name,
    String projectKey,
    String description,
    ProjectStatus status,
    Long ownerId,
    String ownerUsername,
    String ownerFullName,
    LocalDate startDate,
    LocalDate targetEndDate,
    int memberCount,
    int repositoryCount,
    Instant createdAt,
    Instant updatedAt
) {
}
