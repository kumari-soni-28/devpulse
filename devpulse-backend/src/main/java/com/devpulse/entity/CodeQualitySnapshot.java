package com.devpulse.entity;

import com.devpulse.entity.enums.AnalysisProvider;
import com.devpulse.entity.enums.QualityGateStatus;
import jakarta.persistence.*;

import java.time.Instant;

@Entity
@Table(
    name = "code_quality_snapshots",
    indexes = {
        @Index(name = "idx_cq_snapshots_project_analyzed", columnList = "project_id, analyzed_at"),
        @Index(name = "idx_cq_snapshots_repo_analyzed", columnList = "repository_id, analyzed_at"),
        @Index(name = "idx_cq_snapshots_source_tool", columnList = "source_tool"),
        @Index(name = "idx_cq_snapshots_language", columnList = "programming_language")
    }
)
public class CodeQualitySnapshot extends BaseEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "project_id", nullable = false, foreignKey = @ForeignKey(name = "fk_cq_snapshots_project"))
    private Project project;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "repository_id", foreignKey = @ForeignKey(name = "fk_cq_snapshots_repository"))
    private Repository repository;

    @Enumerated(EnumType.STRING)
    @Column(name = "source_tool", nullable = false, length = 40)
    private AnalysisProvider sourceTool;

    @Column(name = "programming_language", length = 60)
    private String programmingLanguage;

    @Column(name = "branch_name", length = 120)
    private String branchName;

    @Column(name = "analysis_status", nullable = false, length = 30)
    private String analysisStatus = "COMPLETED";

    @Column(name = "quality_score")
    private Double qualityScore;

    @Enumerated(EnumType.STRING)
    @Column(name = "quality_gate_status", nullable = false, length = 30)
    private QualityGateStatus qualityGateStatus = QualityGateStatus.NOT_EVALUATED;

    @Column(name = "total_issues")
    private Integer totalIssues;

    @Column(name = "bugs_count")
    private Integer bugsCount;

    @Column(name = "vulnerabilities_count")
    private Integer vulnerabilitiesCount;

    @Column(name = "code_smells_count")
    private Integer codeSmellsCount;

    @Column(name = "critical_issues_count")
    private Integer criticalIssuesCount;

    @Column(name = "high_issues_count")
    private Integer highIssuesCount;

    @Column(name = "medium_issues_count")
    private Integer mediumIssuesCount;

    @Column(name = "low_issues_count")
    private Integer lowIssuesCount;

    @Column(name = "info_issues_count")
    private Integer infoIssuesCount;

    @Column(name = "duplication_percentage")
    private Double duplicationPercentage;

    @Column(name = "duplicated_lines")
    private Integer duplicatedLines;

    @Column(name = "lines_of_code")
    private Integer linesOfCode;

    @Column(name = "test_coverage_percentage")
    private Double testCoveragePercentage;

    @Column(name = "technical_debt_minutes")
    private Integer technicalDebtMinutes;

    @Column(name = "maintainability_rating", length = 5)
    private String maintainabilityRating;

    @Column(name = "reliability_rating", length = 5)
    private String reliabilityRating;

    @Column(name = "security_rating", length = 5)
    private String securityRating;

    @Column(name = "metric_sources_json", length = 4000)
    private String metricSourcesJson;

    @Column(name = "analyzed_at", nullable = false)
    private Instant analyzedAt = Instant.now();

    public CodeQualitySnapshot() {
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

    public AnalysisProvider getSourceTool() {
        return sourceTool;
    }

    public void setSourceTool(AnalysisProvider sourceTool) {
        this.sourceTool = sourceTool;
    }

    public String getProgrammingLanguage() {
        return programmingLanguage;
    }

    public void setProgrammingLanguage(String programmingLanguage) {
        this.programmingLanguage = programmingLanguage;
    }

    public String getBranchName() {
        return branchName;
    }

    public void setBranchName(String branchName) {
        this.branchName = branchName;
    }

    public String getAnalysisStatus() {
        return analysisStatus;
    }

    public void setAnalysisStatus(String analysisStatus) {
        this.analysisStatus = analysisStatus;
    }

    public Double getQualityScore() {
        return qualityScore;
    }

    public void setQualityScore(Double qualityScore) {
        this.qualityScore = qualityScore;
    }

    public QualityGateStatus getQualityGateStatus() {
        return qualityGateStatus;
    }

    public void setQualityGateStatus(QualityGateStatus qualityGateStatus) {
        this.qualityGateStatus = qualityGateStatus;
    }

    public Integer getTotalIssues() {
        return totalIssues;
    }

    public void setTotalIssues(Integer totalIssues) {
        this.totalIssues = totalIssues;
    }

    public Integer getBugsCount() {
        return bugsCount;
    }

    public void setBugsCount(Integer bugsCount) {
        this.bugsCount = bugsCount;
    }

    public Integer getVulnerabilitiesCount() {
        return vulnerabilitiesCount;
    }

    public void setVulnerabilitiesCount(Integer vulnerabilitiesCount) {
        this.vulnerabilitiesCount = vulnerabilitiesCount;
    }

    public Integer getCodeSmellsCount() {
        return codeSmellsCount;
    }

    public void setCodeSmellsCount(Integer codeSmellsCount) {
        this.codeSmellsCount = codeSmellsCount;
    }

    public Integer getCriticalIssuesCount() {
        return criticalIssuesCount;
    }

    public void setCriticalIssuesCount(Integer criticalIssuesCount) {
        this.criticalIssuesCount = criticalIssuesCount;
    }

    public Integer getHighIssuesCount() {
        return highIssuesCount;
    }

    public void setHighIssuesCount(Integer highIssuesCount) {
        this.highIssuesCount = highIssuesCount;
    }

    public Integer getMediumIssuesCount() {
        return mediumIssuesCount;
    }

    public void setMediumIssuesCount(Integer mediumIssuesCount) {
        this.mediumIssuesCount = mediumIssuesCount;
    }

    public Integer getLowIssuesCount() {
        return lowIssuesCount;
    }

    public void setLowIssuesCount(Integer lowIssuesCount) {
        this.lowIssuesCount = lowIssuesCount;
    }

    public Integer getInfoIssuesCount() {
        return infoIssuesCount;
    }

    public void setInfoIssuesCount(Integer infoIssuesCount) {
        this.infoIssuesCount = infoIssuesCount;
    }

    public Double getDuplicationPercentage() {
        return duplicationPercentage;
    }

    public void setDuplicationPercentage(Double duplicationPercentage) {
        this.duplicationPercentage = duplicationPercentage;
    }

    public Integer getDuplicatedLines() {
        return duplicatedLines;
    }

    public void setDuplicatedLines(Integer duplicatedLines) {
        this.duplicatedLines = duplicatedLines;
    }

    public Integer getLinesOfCode() {
        return linesOfCode;
    }

    public void setLinesOfCode(Integer linesOfCode) {
        this.linesOfCode = linesOfCode;
    }

    public Double getTestCoveragePercentage() {
        return testCoveragePercentage;
    }

    public void setTestCoveragePercentage(Double testCoveragePercentage) {
        this.testCoveragePercentage = testCoveragePercentage;
    }

    public Integer getTechnicalDebtMinutes() {
        return technicalDebtMinutes;
    }

    public void setTechnicalDebtMinutes(Integer technicalDebtMinutes) {
        this.technicalDebtMinutes = technicalDebtMinutes;
    }

    public String getMaintainabilityRating() {
        return maintainabilityRating;
    }

    public void setMaintainabilityRating(String maintainabilityRating) {
        this.maintainabilityRating = maintainabilityRating;
    }

    public String getReliabilityRating() {
        return reliabilityRating;
    }

    public void setReliabilityRating(String reliabilityRating) {
        this.reliabilityRating = reliabilityRating;
    }

    public String getSecurityRating() {
        return securityRating;
    }

    public void setSecurityRating(String securityRating) {
        this.securityRating = securityRating;
    }

    public String getMetricSourcesJson() {
        return metricSourcesJson;
    }

    public void setMetricSourcesJson(String metricSourcesJson) {
        this.metricSourcesJson = metricSourcesJson;
    }

    public Instant getAnalyzedAt() {
        return analyzedAt;
    }

    public void setAnalyzedAt(Instant analyzedAt) {
        this.analyzedAt = analyzedAt;
    }
}
