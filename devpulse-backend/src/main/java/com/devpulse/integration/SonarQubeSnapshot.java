package com.devpulse.integration;

import com.devpulse.entity.enums.CodeIssueCategory;
import com.devpulse.entity.enums.CodeIssueSeverity;
import com.devpulse.entity.enums.CodeIssueStatus;
import com.devpulse.entity.enums.QualityGateStatus;

import java.time.Instant;
import java.util.List;

public record SonarQubeSnapshot(
    String projectKey,
    String branchName,
    QualityGateStatus qualityGateStatus,
    Integer bugs,
    Integer vulnerabilities,
    Integer codeSmells,
    Double duplicationPercentage,
    Integer duplicatedLines,
    Integer linesOfCode,
    Double coveragePercentage,
    Integer technicalDebtMinutes,
    String maintainabilityRating,
    String reliabilityRating,
    String securityRating,
    Instant analyzedAt,
    List<SonarIssueData> issues
) {
    public record SonarIssueData(
        String externalKey,
        String ruleId,
        String title,
        String description,
        String filePath,
        Integer lineNumber,
        String language,
        CodeIssueCategory category,
        CodeIssueSeverity severity,
        CodeIssueStatus status,
        Integer remediationMinutes,
        boolean effortEstimated,
        Instant firstDetectedAt,
        Instant lastDetectedAt
    ) {
    }
}
