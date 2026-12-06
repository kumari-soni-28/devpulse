package com.devpulse.dto.request;

import com.devpulse.entity.enums.CodeIssueSeverity;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record TechnicalDebtCreateRequest(
    @NotNull(message = "Project ID is required")
    Long projectId,

    Long repositoryId,
    Long codeIssueId,
    Long assigneeId,

    @NotBlank(message = "Title is required")
    @Size(max = 255, message = "Title cannot exceed 255 characters")
    String title,

    @Size(max = 4000, message = "Description cannot exceed 4000 characters")
    String description,

    @Size(max = 60, message = "Programming language cannot exceed 60 characters")
    String programmingLanguage,

    @NotNull(message = "Severity is required")
    CodeIssueSeverity severity,

    @NotBlank(message = "Category is required")
    @Size(max = 40, message = "Category cannot exceed 40 characters")
    String category,

    @Min(value = 0, message = "Estimated minutes must be >= 0")
    Integer estimatedMinutes,

    boolean estimated,

    @Size(max = 2000, message = "Notes cannot exceed 2000 characters")
    String notes
) {
}
