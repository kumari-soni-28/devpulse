package com.devpulse.dto.request;

import com.devpulse.entity.enums.SprintStatus;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;

public record SprintRequest(
    @NotNull(message = "Project ID is required")
    Long projectId,

    @NotBlank(message = "Sprint name is required")
    @Size(max = 150, message = "Sprint name must not exceed 150 characters")
    String name,

    @Size(max = 1000, message = "Sprint goal must not exceed 1000 characters")
    String goal,

    @NotNull(message = "Start date is required")
    LocalDate startDate,

    @NotNull(message = "End date is required")
    LocalDate endDate,

    SprintStatus status
) {
}
