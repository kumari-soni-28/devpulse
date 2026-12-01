package com.devpulse.dto.response;

public record AuthResponse(
    String accessToken,
    String tokenType,
    long expiresInMs,
    UserResponse user
) {
}
