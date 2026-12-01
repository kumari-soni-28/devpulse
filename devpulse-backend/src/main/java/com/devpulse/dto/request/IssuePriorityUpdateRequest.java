package com.devpulse.dto.request;

import com.devpulse.entity.enums.Priority;
import jakarta.validation.constraints.NotNull;

public record IssuePriorityUpdateRequest(
    @NotNull(message = "Priority is required")
    Priority priority
) {
}
