package com.devpulse.dto.request;

import com.devpulse.entity.enums.IssueStatus;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record IssueStatusUpdateRequest(
    @NotNull(message = "Issue status is required")
    IssueStatus status,

    @Size(max = 2000)
    String resolutionNotes
) {
}
