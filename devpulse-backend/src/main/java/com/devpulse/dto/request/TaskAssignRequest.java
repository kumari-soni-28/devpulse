package com.devpulse.dto.request;

import jakarta.validation.constraints.NotNull;

public record TaskAssignRequest(
    @NotNull(message = "Assignee ID is required")
    Long assigneeId
) {
}
