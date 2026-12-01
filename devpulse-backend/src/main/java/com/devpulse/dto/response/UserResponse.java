package com.devpulse.dto.response;

import com.devpulse.entity.enums.RoleName;

import java.time.Instant;
import java.util.Set;

public record UserResponse(
    Long id,
    String username,
    String email,
    String fullName,
    String jobTitle,
    String githubUsername,
    String avatarUrl,
    String bio,
    boolean active,
    Set<RoleName> roles,
    Instant createdAt,
    Instant updatedAt
) {
}
