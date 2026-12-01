package com.devpulse.dto.request;

import jakarta.validation.constraints.NotNull;

public record IssueAssignRequest(
    @NotNull(message = "Assignee ID is required")
    Long assigneeId
) {
}
