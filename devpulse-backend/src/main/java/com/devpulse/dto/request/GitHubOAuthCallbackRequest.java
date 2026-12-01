package com.devpulse.dto.request;

import jakarta.validation.constraints.NotBlank;

public record GitHubOAuthCallbackRequest(
    @NotBlank(message = "Authorization code is required")
    String code,

    @NotBlank(message = "OAuth state is required")
    String state
) {
}
