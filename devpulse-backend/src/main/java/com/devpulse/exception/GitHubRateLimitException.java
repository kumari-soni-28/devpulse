package com.devpulse.exception;

import com.devpulse.integration.GitHubSyncSnapshot;

import java.time.Instant;

/**
 * Thrown when GitHub rejects or blocks an API request due to primary (403 X-RateLimit-Remaining=0),
 * secondary (403 Retry-After), or 429 rate limiting, or when a persisted scope cooldown is active.
 */
public class GitHubRateLimitException extends ExternalIntegrationException {

    private final Instant retryAt;
    private final GitHubSyncSnapshot.GitHubRateLimitInfo rateLimitInfo;
    private final boolean secondaryLimit;
    private final int upstreamStatus;

    public GitHubRateLimitException(
            String message,
            Instant retryAt,
            GitHubSyncSnapshot.GitHubRateLimitInfo rateLimitInfo,
            boolean secondaryLimit,
            int upstreamStatus,
            Throwable cause
    ) {
        super(message, cause);
        this.retryAt = retryAt;
        this.rateLimitInfo = rateLimitInfo;
        this.secondaryLimit = secondaryLimit;
        this.upstreamStatus = upstreamStatus;
    }

    public GitHubRateLimitException(
            String message,
            Instant retryAt,
            GitHubSyncSnapshot.GitHubRateLimitInfo rateLimitInfo,
            boolean secondaryLimit,
            int upstreamStatus
    ) {
        super(message);
        this.retryAt = retryAt;
        this.rateLimitInfo = rateLimitInfo;
        this.secondaryLimit = secondaryLimit;
        this.upstreamStatus = upstreamStatus;
    }

    public Instant getRetryAt() {
        return retryAt;
    }

    public GitHubSyncSnapshot.GitHubRateLimitInfo getRateLimitInfo() {
        return rateLimitInfo;
    }

    public boolean isSecondaryLimit() {
        return secondaryLimit;
    }

    public int getUpstreamStatus() {
        return upstreamStatus;
    }
}
