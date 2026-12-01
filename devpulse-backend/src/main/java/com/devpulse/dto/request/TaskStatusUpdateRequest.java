package com.devpulse.dto.request;

import com.devpulse.entity.enums.TaskStatus;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

public record TaskStatusUpdateRequest(
    @NotNull(message = "Task status is required")
    TaskStatus status,

    @Min(value = 0, message = "Logged hours must be non-negative")
    Integer loggedHours
) {
}
