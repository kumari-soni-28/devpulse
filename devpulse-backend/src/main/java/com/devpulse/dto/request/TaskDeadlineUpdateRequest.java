package com.devpulse.dto.request;

import jakarta.validation.constraints.NotNull;

import java.time.LocalDate;

public record TaskDeadlineUpdateRequest(
    @NotNull(message = "Due date is required")
    LocalDate dueDate
) {
}
