package com.devpulse.exception;

import com.devpulse.integration.GitHubSyncSnapshot;

import java.time.Instant;

/**
 * Thrown when one or more synchronization stages succeeded before a subsequent stage failed
 * (for example, commits succeeded before issues hit a GitHub rate limit), enabling callers to
 * persist completed-stage data and advance only completed-stage cursors while keeping overall sync FAILED.
 */
public class GitHubPartialSyncException extends ExternalIntegrationException {

    private final GitHubSyncSnapshot partialSnapshot;
    private final Instant retryAt;
    private final boolean rateLimited;
    private final boolean unauthorized;

    public GitHubPartialSyncException(
            String message,
            GitHubSyncSnapshot partialSnapshot,
            Instant retryAt,
            boolean rateLimited,
            boolean unauthorized,
            Throwable cause
    ) {
        super(message, cause);
        this.partialSnapshot = partialSnapshot;
        this.retryAt = retryAt;
        this.rateLimited = rateLimited;
        this.unauthorized = unauthorized;
    }

    public GitHubSyncSnapshot getPartialSnapshot() {
        return partialSnapshot;
    }

    public Instant getRetryAt() {
        return retryAt;
    }

    public boolean isRateLimited() {
        return rateLimited;
    }

    public boolean isUnauthorized() {
        return unauthorized;
    }
}
