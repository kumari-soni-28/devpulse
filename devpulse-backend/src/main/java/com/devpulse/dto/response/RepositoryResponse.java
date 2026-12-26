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
    Instant updatedAt,
    String syncProgress,
    Instant nextRetryAt,
    Integer rateLimitRemaining,
    Integer rateLimitLimit,
    Instant rateLimitResetAt,
    Instant lastCommitSyncedAt,
    Instant lastPrSyncedAt,
    Instant lastIssueSyncedAt
) {
    public RepositoryResponse(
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
        this(
            id, projectId, projectKey, name, fullName, githubOwner, provider, repoUrl, defaultBranch,
            primaryLanguage, description, isPrivate, autoSyncEnabled, starsCount, forksCount, openIssuesCount,
            branchesCount, branchesSummary, syncStatus, syncError, lastSyncedAt, createdAt, updatedAt,
            null, null, null, null, null, null, null, null
        );
    }
}
