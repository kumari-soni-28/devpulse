package com.devpulse.dto.response;

import com.devpulse.entity.enums.ProjectRole;
import com.devpulse.entity.enums.RoleName;

import java.time.Instant;
import java.util.List;
import java.util.Set;

public record TeamMemberSummaryResponse(
    Long userId,
    String username,
    String email,
    String fullName,
    String jobTitle,
    String githubUsername,
    String avatarUrl,
    boolean active,
    String membershipStatus,
    Set<RoleName> roles,
    int assignedProjectsCount,
    List<ProjectMembershipInfo> assignedProjects,
    Instant createdAt,
    Instant updatedAt
) {
    public record ProjectMembershipInfo(
        Long membershipId,
        Long projectId,
        String projectKey,
        String projectName,
        ProjectRole projectRole,
        Instant joinedAt
    ) {}
}
