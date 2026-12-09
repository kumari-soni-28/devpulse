package com.devpulse.dto.response;

public record AiReviewConfigResponse(
    boolean enabled,
    boolean configured,
    String provider,
    String model,
    int maxDiffChars,
    String statusMessage
) {
}
