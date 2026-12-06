package com.devpulse.entity;

import com.devpulse.entity.enums.AnalysisProvider;
import com.devpulse.entity.enums.AnalysisSyncStatus;
import jakarta.persistence.*;

import java.time.Instant;

@Entity
@Table(
    name = "analysis_integrations",
    uniqueConstraints = {
        @UniqueConstraint(name = "uk_analysis_integrations_project_provider", columnNames = {"project_id", "provider"})
    },
    indexes = {
        @Index(name = "idx_analysis_integrations_project_id", columnList = "project_id"),
        @Index(name = "idx_analysis_integrations_auto_sync", columnList = "enabled, auto_sync_enabled")
    }
)
public class AnalysisIntegration extends BaseEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "project_id", nullable = false, foreignKey = @ForeignKey(name = "fk_analysis_integrations_project"))
    private Project project;

    @Enumerated(EnumType.STRING)
    @Column(name = "provider", nullable = false, length = 40)
    private AnalysisProvider provider = AnalysisProvider.SONARQUBE;

    @Column(name = "server_url", length = 500)
    private String serverUrl;

    @Column(name = "project_key", length = 255)
    private String projectKey;

    @Column(name = "organization", length = 150)
    private String organization;

    @Column(name = "branch_name", length = 120)
    private String branchName;

    @Column(name = "encrypted_token", length = 1000)
    private String encryptedToken;

    @Column(name = "auto_sync_enabled", nullable = false)
    private boolean autoSyncEnabled = false;

    @Column(name = "enabled", nullable = false)
    private boolean enabled = true;

    @Enumerated(EnumType.STRING)
    @Column(name = "last_sync_status", nullable = false, length = 30)
    private AnalysisSyncStatus lastSyncStatus = AnalysisSyncStatus.UNCONFIGURED;

    @Column(name = "last_sync_error", length = 1000)
    private String lastSyncError;

    @Column(name = "last_synced_at")
    private Instant lastSyncedAt;

    @Column(name = "last_successful_analysis_at")
    private Instant lastSuccessfulAnalysisAt;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "created_by_id", foreignKey = @ForeignKey(name = "fk_analysis_integrations_created_by"))
    private User createdBy;

    public AnalysisIntegration() {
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

    public AnalysisProvider getProvider() {
        return provider;
    }

    public void setProvider(AnalysisProvider provider) {
        this.provider = provider;
    }

    public String getServerUrl() {
        return serverUrl;
    }

    public void setServerUrl(String serverUrl) {
        this.serverUrl = serverUrl;
    }

    public String getProjectKey() {
        return projectKey;
    }

    public void setProjectKey(String projectKey) {
        this.projectKey = projectKey;
    }

    public String getOrganization() {
        return organization;
    }

    public void setOrganization(String organization) {
        this.organization = organization;
    }

    public String getBranchName() {
        return branchName;
    }

    public void setBranchName(String branchName) {
        this.branchName = branchName;
    }

    public String getEncryptedToken() {
        return encryptedToken;
    }

    public void setEncryptedToken(String encryptedToken) {
        this.encryptedToken = encryptedToken;
    }

    public boolean isAutoSyncEnabled() {
        return autoSyncEnabled;
    }

    public void setAutoSyncEnabled(boolean autoSyncEnabled) {
        this.autoSyncEnabled = autoSyncEnabled;
    }

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public AnalysisSyncStatus getLastSyncStatus() {
        return lastSyncStatus;
    }

    public void setLastSyncStatus(AnalysisSyncStatus lastSyncStatus) {
        this.lastSyncStatus = lastSyncStatus;
    }

    public String getLastSyncError() {
        return lastSyncError;
    }

    public void setLastSyncError(String lastSyncError) {
        this.lastSyncError = lastSyncError;
    }

    public Instant getLastSyncedAt() {
        return lastSyncedAt;
    }

    public void setLastSyncedAt(Instant lastSyncedAt) {
        this.lastSyncedAt = lastSyncedAt;
    }

    public Instant getLastSuccessfulAnalysisAt() {
        return lastSuccessfulAnalysisAt;
    }

    public void setLastSuccessfulAnalysisAt(Instant lastSuccessfulAnalysisAt) {
        this.lastSuccessfulAnalysisAt = lastSuccessfulAnalysisAt;
    }

    public User getCreatedBy() {
        return createdBy;
    }

    public void setCreatedBy(User createdBy) {
        this.createdBy = createdBy;
    }
}
