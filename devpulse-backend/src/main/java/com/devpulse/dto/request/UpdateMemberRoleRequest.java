package com.devpulse.dto.request;

import com.devpulse.entity.enums.ProjectRole;
import jakarta.validation.constraints.NotNull;

public record UpdateMemberRoleRequest(
    @NotNull(message = "Project role is required")
    ProjectRole projectRole
) {
}
