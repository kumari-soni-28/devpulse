package com.devpulse.dto.request;

import com.devpulse.entity.enums.AiFindingStatus;
import jakarta.validation.constraints.NotNull;

public record AiFindingStatusUpdateRequest(
    @NotNull(message = "Finding status is required")
    AiFindingStatus status
) {
}
