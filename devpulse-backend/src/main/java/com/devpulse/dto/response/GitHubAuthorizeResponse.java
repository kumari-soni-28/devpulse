package com.devpulse.dto.response;

import java.time.Instant;

public record GitHubAuthorizeResponse(
    String authorizeUrl,
    String state,
    boolean oauthConfigured
) {
}
