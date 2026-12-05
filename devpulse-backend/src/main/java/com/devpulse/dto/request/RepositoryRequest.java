package com.devpulse.dto.request;

import com.devpulse.entity.enums.GitProvider;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record RepositoryRequest(
    @NotNull(message = "Project ID is required")
    Long projectId,

    @NotBlank(message = "Repository name is required")
    @Size(max = 150)
    String name,

    @NotBlank(message = "Repository full name (owner/repo) is required")
    @Size(max = 255)
    @Pattern(
        regexp = "^[a-zA-Z0-9][a-zA-Z0-9._-]*/[a-zA-Z0-9][a-zA-Z0-9._-]*$",
        message = "Full name must follow owner/repository format (e.g. kumari-soni-28/devpulse)"
    )
    String fullName,

    GitProvider provider,

    @NotBlank(message = "Repository URL is required")
    @Size(max = 500)
    String repoUrl,

    @Size(max = 100)
    String defaultBranch,

    @Size(max = 80)
    String primaryLanguage,

    @Size(max = 500)
    String description,

    Boolean isPrivate
) {
}
