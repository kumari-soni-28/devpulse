package com.devpulse.entity;

import com.devpulse.entity.enums.AnalysisProvider;
import com.devpulse.entity.enums.CodeIssueCategory;
import com.devpulse.entity.enums.CodeIssueSeverity;
import com.devpulse.entity.enums.CodeIssueStatus;
import jakarta.persistence.*;

import java.time.Instant;

@Entity
@Table(
    name = "code_issues",
    uniqueConstraints = {
        @UniqueConstraint(name = "uk_code_issues_project_source_ext", columnNames = {"project_id", "detection_source", "external_issue_key"})
    },
    indexes = {
        @Index(name = "idx_code_issues_project_status", columnList = "project_id, status"),
        @Index(name = "idx_code_issues_repo_severity", columnList = "repository_id, severity"),
        @Index(name = "idx_code_issues_assignee_id", columnList = "assignee_id"),
        @Index(name = "idx_code_issues_category", columnList = "category"),
        @Index(name = "idx_code_issues_detection_source", columnList = "detection_source"),
        @Index(name = "idx_code_issues_language", columnList = "programming_language")
    }
)
public class CodeIssue extends BaseEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "project_id", nullable = false, foreignKey = @ForeignKey(name = "fk_code_issues_project"))
    private Project project;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "repository_id", foreignKey = @ForeignKey(name = "fk_code_issues_repository"))
    private Repository repository;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "assignee_id", foreignKey = @ForeignKey(name = "fk_code_issues_assignee"))
    private User assignee;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "resolved_by_id", foreignKey = @ForeignKey(name = "fk_code_issues_resolved_by"))
    private User resolvedBy;

    @Column(name = "external_issue_key", nullable = false, length = 180)
    private String externalIssueKey;

    @Column(name = "rule_id", length = 140)
    private String ruleId;

    @Column(name = "title", nullable = false, length = 255)
    private String title;

    @Column(name = "description", length = 4000)
    private String description;

    @Column(name = "file_path", length = 500)
    private String filePath;

    @Column(name = "line_number")
    private Integer lineNumber;

    @Column(name = "programming_language", length = 60)
    private String programmingLanguage;

    @Enumerated(EnumType.STRING)
    @Column(name = "category", nullable = false, length = 40)
    private CodeIssueCategory category = CodeIssueCategory.CODE_SMELL;

    @Enumerated(EnumType.STRING)
    @Column(name = "severity", nullable = false, length = 30)
    private CodeIssueSeverity severity = CodeIssueSeverity.MEDIUM;

    @Enumerated(EnumType.STRING)
    @Column(name = "detection_source", nullable = false, length = 40)
    private AnalysisProvider detectionSource;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 30)
    private CodeIssueStatus status = CodeIssueStatus.OPEN;

    @Column(name = "remediation_minutes")
    private Integer remediationMinutes;

    @Column(name = "effort_estimated", nullable = false)
    private boolean effortEstimated = false;

    @Column(name = "resolution_notes", length = 2000)
    private String resolutionNotes;

    @Column(name = "first_detected_at", nullable = false)
    private Instant firstDetectedAt = Instant.now();

    @Column(name = "last_detected_at", nullable = false)
    private Instant lastDetectedAt = Instant.now();

    @Column(name = "resolved_at")
    private Instant resolvedAt;

    public CodeIssue() {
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

    public User getAssignee() {
        return assignee;
    }

    public void setAssignee(User assignee) {
        this.assignee = assignee;
    }

    public User getResolvedBy() {
        return resolvedBy;
    }

    public void setResolvedBy(User resolvedBy) {
        this.resolvedBy = resolvedBy;
    }

    public String getExternalIssueKey() {
        return externalIssueKey;
    }

    public void setExternalIssueKey(String externalIssueKey) {
        this.externalIssueKey = externalIssueKey;
    }

    public String getRuleId() {
        return ruleId;
    }

    public void setRuleId(String ruleId) {
        this.ruleId = ruleId;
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

    public String getFilePath() {
        return filePath;
    }

    public void setFilePath(String filePath) {
        this.filePath = filePath;
    }

    public Integer getLineNumber() {
        return lineNumber;
    }

    public void setLineNumber(Integer lineNumber) {
        this.lineNumber = lineNumber;
    }

    public String getProgrammingLanguage() {
        return programmingLanguage;
    }

    public void setProgrammingLanguage(String programmingLanguage) {
        this.programmingLanguage = programmingLanguage;
    }

    public CodeIssueCategory getCategory() {
        return category;
    }

    public void setCategory(CodeIssueCategory category) {
        this.category = category;
    }

    public CodeIssueSeverity getSeverity() {
        return severity;
    }

    public void setSeverity(CodeIssueSeverity severity) {
        this.severity = severity;
    }

    public AnalysisProvider getDetectionSource() {
        return detectionSource;
    }

    public void setDetectionSource(AnalysisProvider detectionSource) {
        this.detectionSource = detectionSource;
    }

    public CodeIssueStatus getStatus() {
        return status;
    }

    public void setStatus(CodeIssueStatus status) {
        this.status = status;
    }

    public Integer getRemediationMinutes() {
        return remediationMinutes;
    }

    public void setRemediationMinutes(Integer remediationMinutes) {
        this.remediationMinutes = remediationMinutes;
    }

    public boolean isEffortEstimated() {
        return effortEstimated;
    }

    public void setEffortEstimated(boolean effortEstimated) {
        this.effortEstimated = effortEstimated;
    }

    public String getResolutionNotes() {
        return resolutionNotes;
    }

    public void setResolutionNotes(String resolutionNotes) {
        this.resolutionNotes = resolutionNotes;
    }

    public Instant getFirstDetectedAt() {
        return firstDetectedAt;
    }

    public void setFirstDetectedAt(Instant firstDetectedAt) {
        this.firstDetectedAt = firstDetectedAt;
    }

    public Instant getLastDetectedAt() {
        return lastDetectedAt;
    }

    public void setLastDetectedAt(Instant lastDetectedAt) {
        this.lastDetectedAt = lastDetectedAt;
    }

    public Instant getResolvedAt() {
        return resolvedAt;
    }

    public void setResolvedAt(Instant resolvedAt) {
        this.resolvedAt = resolvedAt;
    }
}
