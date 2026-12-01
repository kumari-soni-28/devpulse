package com.devpulse.dto.request;

import com.devpulse.entity.enums.Priority;
import com.devpulse.entity.enums.TaskStatus;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;

public record TaskUpdateRequest(
    Long issueId,

    Long assigneeId,

    @NotBlank(message = "Task title is required")
    @Size(min = 3, max = 255)
    String title,

    @Size(max = 4000)
    String description,

    @NotNull(message = "Task status is required")
    TaskStatus status,

    @NotNull(message = "Priority is required")
    Priority priority,

    @Min(value = 0, message = "Estimated hours must be non-negative")
    Integer estimatedHours,

    @Min(value = 0, message = "Logged hours must be non-negative")
    Integer loggedHours,

    LocalDate dueDate
) {
}
