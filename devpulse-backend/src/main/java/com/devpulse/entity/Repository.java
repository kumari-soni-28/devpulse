package com.devpulse.entity;

import com.devpulse.entity.enums.GitProvider;
import com.devpulse.entity.enums.SyncStatus;
import jakarta.persistence.*;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(
    name = "repositories",
    uniqueConstraints = {
        @UniqueConstraint(name = "uk_repositories_repo_url", columnNames = "repo_url"),
        @UniqueConstraint(name = "uk_repositories_project_fullname", columnNames = {"project_id", "full_name"})
    },
    indexes = {
        @Index(name = "idx_repositories_project_id", columnList = "project_id"),
        @Index(name = "idx_repositories_sync_status", columnList = "sync_status"),
        @Index(name = "idx_repositories_language", columnList = "primary_language")
    }
)
public class Repository extends BaseEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "project_id", nullable = false, foreignKey = @ForeignKey(name = "fk_repositories_project"))
    private Project project;

    @Column(name = "name", nullable = false, length = 150)
    private String name;

    @Column(name = "full_name", nullable = false, length = 255)
    private String fullName;

    @Enumerated(EnumType.STRING)
    @Column(name = "provider", nullable = false, length = 30)
    private GitProvider provider = GitProvider.GITHUB;

    @Column(name = "repo_url", nullable = false, length = 500)
    private String repoUrl;

    @Column(name = "default_branch", nullable = false, length = 100)
    private String defaultBranch = "main";

    @Column(name = "primary_language", length = 80)
    private String primaryLanguage;

    @Column(name = "description", length = 500)
    private String description;

    @Column(name = "is_private", nullable = false)
    private boolean isPrivate = false;

    @Column(name = "stars_count", nullable = false)
    private int starsCount = 0;

    @Column(name = "forks_count", nullable = false)
    private int forksCount = 0;

    @Column(name = "open_issues_count", nullable = false)
    private int openIssuesCount = 0;

    @Column(name = "branches_count", nullable = false)
    private int branchesCount = 0;

    @Column(name = "branches_summary", length = 1000)
    private String branchesSummary;

    @Enumerated(EnumType.STRING)
    @Column(name = "sync_status", nullable = false, length = 30)
    private SyncStatus syncStatus = SyncStatus.PENDING;

    @Column(name = "sync_error", length = 500)
    private String syncError;

    @Column(name = "sync_progress", length = 120)
    private String syncProgress;

    @Column(name = "sync_locked_until")
    private Instant syncLockedUntil;

    @Column(name = "next_retry_at")
    private Instant nextRetryAt;

    @Column(name = "rate_limit_remaining")
    private Integer rateLimitRemaining;

    @Column(name = "rate_limit_limit")
    private Integer rateLimitLimit;

    @Column(name = "rate_limit_reset_at")
    private Instant rateLimitResetAt;

    @Column(name = "last_synced_at")
    private Instant lastSyncedAt;

    @Column(name = "last_commit_synced_at")
    private Instant lastCommitSyncedAt;

    @Column(name = "last_pr_synced_at")
    private Instant lastPrSyncedAt;

    @Column(name = "last_issue_synced_at")
    private Instant lastIssueSyncedAt;

    @Column(name = "github_owner", length = 120)
    private String githubOwner;

    @Column(name = "auto_sync_enabled", nullable = false)
    private boolean autoSyncEnabled = true;

    @OneToMany(mappedBy = "repository", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<Commit> commits = new ArrayList<>();

    @OneToMany(mappedBy = "repository", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<PullRequest> pullRequests = new ArrayList<>();

    public Repository() {
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public Project getProject() {
        return project;
    }

    public void setProject(Project project) {
        this.project = project;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getFullName() {
        return fullName;
    }

    public void setFullName(String fullName) {
        this.fullName = fullName;
    }

    public GitProvider getProvider() {
        return provider;
    }

    public void setProvider(GitProvider provider) {
        this.provider = provider;
    }

    public String getRepoUrl() {
        return repoUrl;
    }

    public void setRepoUrl(String repoUrl) {
        this.repoUrl = repoUrl;
    }

    public String getDefaultBranch() {
        return defaultBranch;
    }

    public void setDefaultBranch(String defaultBranch) {
        this.defaultBranch = defaultBranch;
    }

    public String getPrimaryLanguage() {
        return primaryLanguage;
    }

    public void setPrimaryLanguage(String primaryLanguage) {
        this.primaryLanguage = primaryLanguage;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public boolean isPrivate() {
        return isPrivate;
    }

    public void setPrivate(boolean isPrivate) {
        this.isPrivate = isPrivate;
    }

    public int getStarsCount() {
        return starsCount;
    }

    public void setStarsCount(int starsCount) {
        this.starsCount = starsCount;
    }

    public int getForksCount() {
        return forksCount;
    }

    public void setForksCount(int forksCount) {
        this.forksCount = forksCount;
    }

    public int getOpenIssuesCount() {
        return openIssuesCount;
    }

    public void setOpenIssuesCount(int openIssuesCount) {
        this.openIssuesCount = openIssuesCount;
    }

    public SyncStatus getSyncStatus() {
        return syncStatus;
    }

    public void setSyncStatus(SyncStatus syncStatus) {
        this.syncStatus = syncStatus;
    }

    public String getSyncError() {
        return syncError;
    }

    public void setSyncError(String syncError) {
        this.syncError = syncError;
    }

    public Instant getLastSyncedAt() {
        return lastSyncedAt;
    }

    public void setLastSyncedAt(Instant lastSyncedAt) {
        this.lastSyncedAt = lastSyncedAt;
    }

    public List<Commit> getCommits() {
        return commits;
    }

    public void setCommits(List<Commit> commits) {
        this.commits = commits;
    }

    public List<PullRequest> getPullRequests() {
        return pullRequests;
    }

    public void setPullRequests(List<PullRequest> pullRequests) {
        this.pullRequests = pullRequests;
    }

    public String getGithubOwner() {
        return githubOwner;
    }

    public void setGithubOwner(String githubOwner) {
        this.githubOwner = githubOwner;
    }

    public boolean isAutoSyncEnabled() {
        return autoSyncEnabled;
    }

    public void setAutoSyncEnabled(boolean autoSyncEnabled) {
        this.autoSyncEnabled = autoSyncEnabled;
    }

    public int getBranchesCount() {
        return branchesCount;
    }

    public void setBranchesCount(int branchesCount) {
        this.branchesCount = branchesCount;
    }

    public String getBranchesSummary() {
        return branchesSummary;
    }

    public void setBranchesSummary(String branchesSummary) {
        this.branchesSummary = branchesSummary;
    }

    public String getSyncProgress() {
        return syncProgress;
    }

    public void setSyncProgress(String syncProgress) {
        this.syncProgress = syncProgress;
    }

    public Instant getSyncLockedUntil() {
        return syncLockedUntil;
    }

    public void setSyncLockedUntil(Instant syncLockedUntil) {
        this.syncLockedUntil = syncLockedUntil;
    }

    public Instant getNextRetryAt() {
        return nextRetryAt;
    }

    public void setNextRetryAt(Instant nextRetryAt) {
        this.nextRetryAt = nextRetryAt;
    }

    public Integer getRateLimitRemaining() {
        return rateLimitRemaining;
    }

    public void setRateLimitRemaining(Integer rateLimitRemaining) {
        this.rateLimitRemaining = rateLimitRemaining;
    }

    public Integer getRateLimitLimit() {
        return rateLimitLimit;
    }

    public void setRateLimitLimit(Integer rateLimitLimit) {
        this.rateLimitLimit = rateLimitLimit;
    }

    public Instant getRateLimitResetAt() {
        return rateLimitResetAt;
    }

    public void setRateLimitResetAt(Instant rateLimitResetAt) {
        this.rateLimitResetAt = rateLimitResetAt;
    }

    public Instant getLastCommitSyncedAt() {
        return lastCommitSyncedAt;
    }

    public void setLastCommitSyncedAt(Instant lastCommitSyncedAt) {
        this.lastCommitSyncedAt = lastCommitSyncedAt;
    }

    public Instant getLastPrSyncedAt() {
        return lastPrSyncedAt;
    }

    public void setLastPrSyncedAt(Instant lastPrSyncedAt) {
        this.lastPrSyncedAt = lastPrSyncedAt;
    }

    public Instant getLastIssueSyncedAt() {
        return lastIssueSyncedAt;
    }

    public void setLastIssueSyncedAt(Instant lastIssueSyncedAt) {
        this.lastIssueSyncedAt = lastIssueSyncedAt;
    }
}
