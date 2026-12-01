package com.devpulse.dto.request;

import com.devpulse.entity.enums.ProjectStatus;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;

public record ProjectRequest(
    @NotBlank(message = "Project name is required")
    @Size(min = 2, max = 150, message = "Project name must be between 2 and 150 characters")
    String name,

    @NotBlank(message = "Project key is required")
    @Size(min = 2, max = 20, message = "Project key must be between 2 and 20 characters")
    @Pattern(regexp = "^[A-Z0-9_-]+$", message = "Project key must be uppercase alphanumeric, underscore, or hyphen")
    String projectKey,

    @Size(max = 4000)
    String description,

    ProjectStatus status,

    LocalDate startDate,

    LocalDate targetEndDate
) {
}
