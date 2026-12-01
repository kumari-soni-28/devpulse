package com.devpulse.dto.response;

import java.time.Instant;

public record GitHubConnectionStatusResponse(
    boolean connected,
    String githubLogin,
    String avatarUrl,
    String tokenScope,
    Instant connectedAt,
    boolean oauthConfigured,
    GitHubRateLimitResponse rateLimit
) {
    public record GitHubRateLimitResponse(
        int limit,
        int remaining,
        Instant resetAt
    ) {
    }
}
