package com.devpulse.exception;

/**
 * Thrown when GitHub rejects an API call with HTTP 401 due to an invalid, revoked, or expired OAuth/API token.
 */
public class GitHubUnauthorizedException extends ExternalIntegrationException {

    public GitHubUnauthorizedException(String message, Throwable cause) {
        super(message, cause);
    }

    public GitHubUnauthorizedException(String message) {
        super(message);
    }
}
