package com.devpulse.dto.response;

import com.devpulse.entity.enums.QualityGateStatus;

import java.time.Instant;
import java.util.List;

public record QualityGateStatusResponse(
    Long projectId,
    String projectName,
    QualityGateStatus status,
    Instant evaluatedAt,
    Integer maxCriticalIssues,
    Integer maxHighIssues,
    Double minTestCoverage,
    Double maxDuplicationPercentage,
    Integer maxTechnicalDebtMinutes,
    boolean enforceSonarQualityGate,
    List<CriterionEvaluation> criteria
) {
    public record CriterionEvaluation(
        String criterion,
        String label,
        String threshold,
        String actualValue,
        QualityGateStatus status,
        String sourceTool,
        String message
    ) {
    }
}
