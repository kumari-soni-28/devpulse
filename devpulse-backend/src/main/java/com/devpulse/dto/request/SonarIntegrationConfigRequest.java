package com.devpulse.dto.request;

import com.devpulse.entity.enums.AnalysisProvider;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record SonarIntegrationConfigRequest(
    @NotNull(message = "Provider is required")
    AnalysisProvider provider,

    @Size(max = 500, message = "Server URL cannot exceed 500 characters")
    String serverUrl,

    @NotBlank(message = "Sonar project key is required")
    @Size(max = 255, message = "Project key cannot exceed 255 characters")
    String projectKey,

    @Size(max = 150, message = "Organization cannot exceed 150 characters")
    String organization,

    @Size(max = 120, message = "Branch name cannot exceed 120 characters")
    String branchName,

    @Size(max = 500, message = "Token cannot exceed 500 characters")
    String token,

    boolean clearToken,
    boolean autoSyncEnabled,
    boolean enabled
) {
}
