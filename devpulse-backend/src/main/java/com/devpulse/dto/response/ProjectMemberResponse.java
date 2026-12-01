package com.devpulse.dto.response;

import com.devpulse.entity.enums.ProjectRole;

import java.time.Instant;

public record ProjectMemberResponse(
    Long id,
    Long projectId,
    Long userId,
    String username,
    String fullName,
    String email,
    ProjectRole projectRole,
    Instant joinedAt
) {
}
