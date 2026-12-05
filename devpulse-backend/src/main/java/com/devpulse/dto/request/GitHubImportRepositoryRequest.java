package com.devpulse.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

public record GitHubImportRepositoryRequest(
    @NotNull(message = "Project ID is required")
    Long projectId,

    @NotBlank(message = "Repository full name (owner/repo) is required")
    @Pattern(
        regexp = "^[a-zA-Z0-9][a-zA-Z0-9._-]*/[a-zA-Z0-9][a-zA-Z0-9._-]*$",
        message = "Full name must follow owner/repository format (e.g. kumari-soni-28/devpulse)"
    )
    String fullName,

    Boolean syncImmediately
) {
}
