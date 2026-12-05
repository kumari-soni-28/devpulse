package com.devpulse.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record RepositoryUpdateRequest(
    @NotBlank(message = "Repository name is required")
    @Size(max = 150)
    String name,

    @NotBlank(message = "Default branch is required")
    @Size(max = 100)
    String defaultBranch,

    @Size(max = 80)
    String primaryLanguage,

    @Size(max = 500)
    String description,

    Boolean isPrivate,

    Boolean autoSyncEnabled
) {
    public RepositoryUpdateRequest(
            String name,
            String defaultBranch,
            String primaryLanguage,
            String description,
            Boolean isPrivate
    ) {
        this(name, defaultBranch, primaryLanguage, description, isPrivate, null);
    }
}
