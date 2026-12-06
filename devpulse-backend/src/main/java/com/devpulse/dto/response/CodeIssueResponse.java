package com.devpulse.dto.response;

import com.devpulse.entity.enums.AnalysisProvider;
import com.devpulse.entity.enums.CodeIssueCategory;
import com.devpulse.entity.enums.CodeIssueSeverity;
import com.devpulse.entity.enums.CodeIssueStatus;

import java.time.Instant;

public record CodeIssueResponse(
    Long id,
    Long projectId,
    String projectName,
    Long repositoryId,
    String repositoryName,
    Long assigneeId,
    String assigneeName,
    Long resolvedById,
    String resolvedByName,
    String externalIssueKey,
    String ruleId,
    String title,
    String description,
    String filePath,
    Integer lineNumber,
    String programmingLanguage,
    CodeIssueCategory category,
    CodeIssueSeverity severity,
    AnalysisProvider detectionSource,
    CodeIssueStatus status,
    Integer remediationMinutes,
    boolean effortEstimated,
    String resolutionNotes,
    Instant firstDetectedAt,
    Instant lastDetectedAt,
    Instant resolvedAt,
    Instant createdAt,
    Instant updatedAt
) {
}
