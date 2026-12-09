package com.devpulse.dto.request;

import com.devpulse.entity.enums.SecurityAlertStatus;
import jakarta.validation.constraints.NotNull;

public record SecurityAlertStatusUpdateRequest(
    @NotNull(message = "Alert status is required")
    SecurityAlertStatus status
) {
}
