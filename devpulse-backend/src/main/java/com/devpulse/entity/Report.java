package com.devpulse.entity;

import com.devpulse.entity.enums.ReportType;
import jakarta.persistence.*;

import java.time.Instant;
import java.time.LocalDate;

@Entity
@Table(
    name = "reports",
    indexes = {
        @Index(name = "idx_reports_project_id", columnList = "project_id"),
        @Index(name = "idx_reports_generated_by_id", columnList = "generated_by_id"),
        @Index(name = "idx_reports_type", columnList = "report_type")
    }
)
public class Report extends BaseEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "project_id", nullable = false, foreignKey = @ForeignKey(name = "fk_reports_project"))
    private Project project;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "generated_by_id", nullable = false, foreignKey = @ForeignKey(name = "fk_reports_generated_by"))
    private User generatedBy;

    @Column(name = "title", nullable = false, length = 200)
    private String title;

    @Enumerated(EnumType.STRING)
    @Column(name = "report_type", nullable = false, length = 40)
    private ReportType reportType;

    @Column(name = "period_start", nullable = false)
    private LocalDate periodStart;

    @Column(name = "period_end", nullable = false)
    private LocalDate periodEnd;

    @Column(name = "total_commits", nullable = false)
    private int totalCommits = 0;

    @Column(name = "total_pull_requests", nullable = false)
    private int totalPullRequests = 0;

    @Column(name = "merged_pull_requests", nullable = false)
    private int mergedPullRequests = 0;

    @Column(name = "open_issues_count", nullable = false)
    private int openIssuesCount = 0;

    @Column(name = "resolved_issues_count", nullable = false)
    private int resolvedIssuesCount = 0;

    @Column(name = "completed_tasks_count", nullable = false)
    private int completedTasksCount = 0;

    @Column(name = "overdue_tasks_count", nullable = false)
    private int overdueTasksCount = 0;

    @Column(name = "summary_json", length = 8000)
    private String summaryJson;

    @Column(name = "generated_at", nullable = false)
    private Instant generatedAt = Instant.now();

    public Report() {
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

    public User getGeneratedBy() {
        return generatedBy;
    }

    public void setGeneratedBy(User generatedBy) {
        this.generatedBy = generatedBy;
    }

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public ReportType getReportType() {
        return reportType;
    }

    public void setReportType(ReportType reportType) {
        this.reportType = reportType;
    }

    public LocalDate getPeriodStart() {
        return periodStart;
    }

    public void setPeriodStart(LocalDate periodStart) {
        this.periodStart = periodStart;
    }

    public LocalDate getPeriodEnd() {
        return periodEnd;
    }

    public void setPeriodEnd(LocalDate periodEnd) {
        this.periodEnd = periodEnd;
    }

    public int getTotalCommits() {
        return totalCommits;
    }

    public void setTotalCommits(int totalCommits) {
        this.totalCommits = totalCommits;
    }

    public int getTotalPullRequests() {
        return totalPullRequests;
    }

    public void setTotalPullRequests(int totalPullRequests) {
        this.totalPullRequests = totalPullRequests;
    }

    public int getMergedPullRequests() {
        return mergedPullRequests;
    }

    public void setMergedPullRequests(int mergedPullRequests) {
        this.mergedPullRequests = mergedPullRequests;
    }

    public int getOpenIssuesCount() {
        return openIssuesCount;
    }

    public void setOpenIssuesCount(int openIssuesCount) {
        this.openIssuesCount = openIssuesCount;
    }

    public int getResolvedIssuesCount() {
        return resolvedIssuesCount;
    }

    public void setResolvedIssuesCount(int resolvedIssuesCount) {
        this.resolvedIssuesCount = resolvedIssuesCount;
    }

    public int getCompletedTasksCount() {
        return completedTasksCount;
    }

    public void setCompletedTasksCount(int completedTasksCount) {
        this.completedTasksCount = completedTasksCount;
    }

    public int getOverdueTasksCount() {
        return overdueTasksCount;
    }

    public void setOverdueTasksCount(int overdueTasksCount) {
        this.overdueTasksCount = overdueTasksCount;
    }

    public String getSummaryJson() {
        return summaryJson;
    }

    public void setSummaryJson(String summaryJson) {
        this.summaryJson = summaryJson;
    }

    public Instant getGeneratedAt() {
        return generatedAt;
    }

    public void setGeneratedAt(Instant generatedAt) {
        this.generatedAt = generatedAt;
    }
}
