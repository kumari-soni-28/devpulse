package com.devpulse.dto.response;

import com.devpulse.entity.enums.GitProvider;
import com.devpulse.entity.enums.SyncStatus;

import java.time.Instant;

public record RepositoryResponse(
    Long id,
    Long projectId,
    String projectKey,
    String name,
    String fullName,
    String githubOwner,
    GitProvider provider,
    String repoUrl,
    String defaultBranch,
    String primaryLanguage,
    String description,
    boolean isPrivate,
    boolean autoSyncEnabled,
    int starsCount,
    int forksCount,
    int openIssuesCount,
    int branchesCount,
    String branchesSummary,
    SyncStatus syncStatus,
    String syncError,
    Instant lastSyncedAt,
    Instant createdAt,
    Instant updatedAt
) {
}
