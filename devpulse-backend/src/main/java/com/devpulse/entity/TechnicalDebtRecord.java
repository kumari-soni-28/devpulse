package com.devpulse.entity;

import com.devpulse.entity.enums.AnalysisProvider;
import com.devpulse.entity.enums.CodeIssueSeverity;
import com.devpulse.entity.enums.TechnicalDebtStatus;
import jakarta.persistence.*;

import java.time.Instant;

@Entity
@Table(
    name = "technical_debt_records",
    uniqueConstraints = {
        @UniqueConstraint(name = "uk_tech_debt_code_issue", columnNames = {"code_issue_id"})
    },
    indexes = {
        @Index(name = "idx_tech_debt_project_status", columnList = "project_id, remediation_status"),
        @Index(name = "idx_tech_debt_repo_id", columnList = "repository_id"),
        @Index(name = "idx_tech_debt_language", columnList = "programming_language"),
        @Index(name = "idx_tech_debt_severity", columnList = "severity"),
        @Index(name = "idx_tech_debt_assignee_id", columnList = "assignee_id")
    }
)
public class TechnicalDebtRecord extends BaseEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "project_id", nullable = false, foreignKey = @ForeignKey(name = "fk_tech_debt_project"))
    private Project project;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "repository_id", foreignKey = @ForeignKey(name = "fk_tech_debt_repository"))
    private Repository repository;

    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "code_issue_id", foreignKey = @ForeignKey(name = "fk_tech_debt_code_issue"))
    private CodeIssue codeIssue;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "assignee_id", foreignKey = @ForeignKey(name = "fk_tech_debt_assignee"))
    private User assignee;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "created_by_id", foreignKey = @ForeignKey(name = "fk_tech_debt_created_by"))
    private User createdBy;

    @Column(name = "title", nullable = false, length = 255)
    private String title;

    @Column(name = "description", length = 4000)
    private String description;

    @Column(name = "programming_language", length = 60)
    private String programmingLanguage;

    @Enumerated(EnumType.STRING)
    @Column(name = "severity", nullable = false, length = 30)
    private CodeIssueSeverity severity = CodeIssueSeverity.MEDIUM;

    @Column(name = "category", nullable = false, length = 40)
    private String category = "MAINTAINABILITY";

    @Enumerated(EnumType.STRING)
    @Column(name = "source_tool", nullable = false, length = 40)
    private AnalysisProvider sourceTool = AnalysisProvider.MANUAL;

    @Column(name = "estimated_minutes")
    private Integer estimatedMinutes;

    @Column(name = "is_estimated", nullable = false)
    private boolean estimated = false;

    @Column(name = "remaining_minutes")
    private Integer remainingMinutes;

    @Enumerated(EnumType.STRING)
    @Column(name = "remediation_status", nullable = false, length = 30)
    private TechnicalDebtStatus remediationStatus = TechnicalDebtStatus.OPEN;

    @Column(name = "notes", length = 2000)
    private String notes;

    @Column(name = "resolved_at")
    private Instant resolvedAt;

    public TechnicalDebtRecord() {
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

    public Repository getRepository() {
        return repository;
    }

    public void setRepository(Repository repository) {
        this.repository = repository;
    }

    public CodeIssue getCodeIssue() {
        return codeIssue;
    }

    public void setCodeIssue(CodeIssue codeIssue) {
        this.codeIssue = codeIssue;
    }

    public User getAssignee() {
        return assignee;
    }

    public void setAssignee(User assignee) {
        this.assignee = assignee;
    }

    public User getCreatedBy() {
        return createdBy;
    }

    public void setCreatedBy(User createdBy) {
        this.createdBy = createdBy;
    }

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public String getProgrammingLanguage() {
        return programmingLanguage;
    }

    public void setProgrammingLanguage(String programmingLanguage) {
        this.programmingLanguage = programmingLanguage;
    }

    public CodeIssueSeverity getSeverity() {
        return severity;
    }

    public void setSeverity(CodeIssueSeverity severity) {
        this.severity = severity;
    }

    public String getCategory() {
        return category;
    }

    public void setCategory(String category) {
        this.category = category;
    }

    public AnalysisProvider getSourceTool() {
        return sourceTool;
    }

    public void setSourceTool(AnalysisProvider sourceTool) {
        this.sourceTool = sourceTool;
    }

    public Integer getEstimatedMinutes() {
        return estimatedMinutes;
    }

    public void setEstimatedMinutes(Integer estimatedMinutes) {
        this.estimatedMinutes = estimatedMinutes;
    }

    public boolean isEstimated() {
        return estimated;
    }

    public void setEstimated(boolean estimated) {
        this.estimated = estimated;
    }

    public Integer getRemainingMinutes() {
        return remainingMinutes;
    }

    public void setRemainingMinutes(Integer remainingMinutes) {
        this.remainingMinutes = remainingMinutes;
    }

    public TechnicalDebtStatus getRemediationStatus() {
        return remediationStatus;
    }

    public void setRemediationStatus(TechnicalDebtStatus remediationStatus) {
        this.remediationStatus = remediationStatus;
    }

    public String getNotes() {
        return notes;
    }

    public void setNotes(String notes) {
        this.notes = notes;
    }

    public Instant getResolvedAt() {
        return resolvedAt;
    }

    public void setResolvedAt(Instant resolvedAt) {
        this.resolvedAt = resolvedAt;
    }
}
