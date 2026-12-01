package com.devpulse.dto.request;

import com.devpulse.entity.enums.ProjectRole;
import jakarta.validation.constraints.NotNull;

public record ProjectMemberRequest(
    @NotNull(message = "User ID is required")
    Long userId,

    @NotNull(message = "Project role is required")
    ProjectRole projectRole
) {
}
