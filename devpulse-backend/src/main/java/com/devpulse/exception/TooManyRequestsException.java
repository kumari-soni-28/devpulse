package com.devpulse.exception;

import java.time.Instant;

public class TooManyRequestsException extends RuntimeException {

    private final Instant retryAfterAt;

    public TooManyRequestsException(String message) {
        this(message, null);
    }

    public TooManyRequestsException(String message, Instant retryAfterAt) {
        super(message);
        this.retryAfterAt = retryAfterAt;
    }

    public Instant getRetryAfterAt() {
        return retryAfterAt;
    }
}
