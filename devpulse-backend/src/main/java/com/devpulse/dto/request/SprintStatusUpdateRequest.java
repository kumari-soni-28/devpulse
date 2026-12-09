package com.devpulse.dto.request;

import com.devpulse.entity.enums.SprintStatus;
import jakarta.validation.constraints.NotNull;

public record SprintStatusUpdateRequest(
    @NotNull(message = "Sprint status is required")
    SprintStatus status
) {
}
