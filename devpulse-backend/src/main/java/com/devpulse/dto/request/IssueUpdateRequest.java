package com.devpulse.dto.request;

import com.devpulse.entity.enums.IssueStatus;
import com.devpulse.entity.enums.IssueType;
import com.devpulse.entity.enums.Priority;
import com.devpulse.entity.enums.Severity;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;

public record IssueUpdateRequest(
    Long repositoryId,

    Long assigneeId,

    @NotBlank(message = "Issue title is required")
    @Size(min = 3, max = 255)
    String title,

    @Size(max = 4000)
    String description,

    @NotNull(message = "Issue type is required")
    IssueType issueType,

    @NotNull(message = "Issue status is required")
    IssueStatus status,

    @NotNull(message = "Priority is required")
    Priority priority,

    @NotNull(message = "Severity is required")
    Severity severity,

    @Size(max = 2000)
    String resolutionNotes,

    LocalDate dueDate
) {
}
