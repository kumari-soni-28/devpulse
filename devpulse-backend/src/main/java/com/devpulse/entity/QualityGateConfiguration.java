package com.devpulse.entity;

import jakarta.persistence.*;

@Entity
@Table(
    name = "quality_gate_configurations",
    uniqueConstraints = {
        @UniqueConstraint(name = "uk_quality_gate_project", columnNames = {"project_id"})
    }
)
public class QualityGateConfiguration extends BaseEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "project_id", nullable = false, foreignKey = @ForeignKey(name = "fk_quality_gate_project"))
    private Project project;

    @Column(name = "max_critical_issues")
    private Integer maxCriticalIssues;

    @Column(name = "max_high_issues")
    private Integer maxHighIssues;

    @Column(name = "min_test_coverage")
    private Double minTestCoverage;

    @Column(name = "max_duplication_percentage")
    private Double maxDuplicationPercentage;

    @Column(name = "max_technical_debt_minutes")
    private Integer maxTechnicalDebtMinutes;

    @Column(name = "enforce_sonar_quality_gate", nullable = false)
    private boolean enforceSonarQualityGate = true;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "updated_by_id", foreignKey = @ForeignKey(name = "fk_quality_gate_updated_by"))
    private User updatedBy;

    public QualityGateConfiguration() {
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

    public Integer getMaxCriticalIssues() {
        return maxCriticalIssues;
    }

    public void setMaxCriticalIssues(Integer maxCriticalIssues) {
        this.maxCriticalIssues = maxCriticalIssues;
    }

    public Integer getMaxHighIssues() {
        return maxHighIssues;
    }

    public void setMaxHighIssues(Integer maxHighIssues) {
        this.maxHighIssues = maxHighIssues;
    }

    public Double getMinTestCoverage() {
        return minTestCoverage;
    }

    public void setMinTestCoverage(Double minTestCoverage) {
        this.minTestCoverage = minTestCoverage;
    }

    public Double getMaxDuplicationPercentage() {
        return maxDuplicationPercentage;
    }

    public void setMaxDuplicationPercentage(Double maxDuplicationPercentage) {
        this.maxDuplicationPercentage = maxDuplicationPercentage;
    }

    public Integer getMaxTechnicalDebtMinutes() {
        return maxTechnicalDebtMinutes;
    }

    public void setMaxTechnicalDebtMinutes(Integer maxTechnicalDebtMinutes) {
        this.maxTechnicalDebtMinutes = maxTechnicalDebtMinutes;
    }

    public boolean isEnforceSonarQualityGate() {
        return enforceSonarQualityGate;
    }

    public void setEnforceSonarQualityGate(boolean enforceSonarQualityGate) {
        this.enforceSonarQualityGate = enforceSonarQualityGate;
    }

    public User getUpdatedBy() {
        return updatedBy;
    }

    public void setUpdatedBy(User updatedBy) {
        this.updatedBy = updatedBy;
    }
}
