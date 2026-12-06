package com.devpulse.dto.response;

import com.devpulse.entity.enums.AnalysisProvider;
import com.devpulse.entity.enums.CodeIssueSeverity;
import com.devpulse.entity.enums.TechnicalDebtStatus;

import java.time.Instant;

public record TechnicalDebtRecordResponse(
    Long id,
    Long projectId,
    String projectName,
    Long repositoryId,
    String repositoryName,
    Long codeIssueId,
    Long assigneeId,
    String assigneeName,
    Long createdById,
    String createdByName,
    String title,
    String description,
    String programmingLanguage,
    CodeIssueSeverity severity,
    String category,
    AnalysisProvider sourceTool,
    Integer estimatedMinutes,
    boolean estimated,
    Integer remainingMinutes,
    TechnicalDebtStatus remediationStatus,
    String notes,
    Instant resolvedAt,
    Instant createdAt,
    Instant updatedAt
) {
}
