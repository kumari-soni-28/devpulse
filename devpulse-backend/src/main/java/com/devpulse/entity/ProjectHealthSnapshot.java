package com.devpulse.entity;

import jakarta.persistence.*;

import java.time.Instant;

@Entity
@Table(
    name = "project_health_snapshots",
    indexes = {
        @Index(name = "idx_health_snapshots_project_recorded", columnList = "project_id, recorded_at")
    }
)
public class ProjectHealthSnapshot extends BaseEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "project_id", nullable = false, foreignKey = @ForeignKey(name = "fk_health_snapshots_project"))
    private Project project;

    @Column(name = "score", nullable = false)
    private int score;

    @Column(name = "health_status", nullable = false, length = 30)
    private String healthStatus;

    @Column(name = "issue_resolution_score")
    private Double issueResolutionScore;

    @Column(name = "pr_activity_score")
    private Double prActivityScore;

    @Column(name = "stale_issue_score")
    private Double staleIssueScore;

    @Column(name = "repo_activity_score")
    private Double repoActivityScore;

    @Column(name = "task_completion_score")
    private Double taskCompletionScore;

    @Column(name = "overdue_task_score")
    private Double overdueTaskScore;

    @Column(name = "explanation", nullable = false, length = 2000)
    private String explanation;

    @Column(name = "recorded_at", nullable = false)
    private Instant recordedAt = Instant.now();

    public ProjectHealthSnapshot() {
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

    public int getScore() {
        return score;
    }

    public void setScore(int score) {
        this.score = score;
    }

    public String getHealthStatus() {
        return healthStatus;
    }

    public void setHealthStatus(String healthStatus) {
        this.healthStatus = healthStatus;
    }

    public Double getIssueResolutionScore() {
        return issueResolutionScore;
    }

    public void setIssueResolutionScore(Double issueResolutionScore) {
        this.issueResolutionScore = issueResolutionScore;
    }

    public Double getPrActivityScore() {
        return prActivityScore;
    }

    public void setPrActivityScore(Double prActivityScore) {
        this.prActivityScore = prActivityScore;
    }

    public Double getStaleIssueScore() {
        return staleIssueScore;
    }

    public void setStaleIssueScore(Double staleIssueScore) {
        this.staleIssueScore = staleIssueScore;
    }

    public Double getRepoActivityScore() {
        return repoActivityScore;
    }

    public void setRepoActivityScore(Double repoActivityScore) {
        this.repoActivityScore = repoActivityScore;
    }

    public Double getTaskCompletionScore() {
        return taskCompletionScore;
    }

    public void setTaskCompletionScore(Double taskCompletionScore) {
        this.taskCompletionScore = taskCompletionScore;
    }

    public Double getOverdueTaskScore() {
        return overdueTaskScore;
    }

    public void setOverdueTaskScore(Double overdueTaskScore) {
        this.overdueTaskScore = overdueTaskScore;
    }

    public String getExplanation() {
        return explanation;
    }

    public void setExplanation(String explanation) {
        this.explanation = explanation;
    }

    public Instant getRecordedAt() {
        return recordedAt;
    }

    public void setRecordedAt(Instant recordedAt) {
        this.recordedAt = recordedAt;
    }
}
