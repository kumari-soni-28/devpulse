package com.devpulse.dto.request;

import com.devpulse.entity.enums.CodeIssueStatus;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record CodeIssueStatusUpdateRequest(
    @NotNull(message = "Code issue status is required")
    CodeIssueStatus status,

    @Size(max = 2000, message = "Resolution notes cannot exceed 2000 characters")
    String resolutionNotes
) {
}
