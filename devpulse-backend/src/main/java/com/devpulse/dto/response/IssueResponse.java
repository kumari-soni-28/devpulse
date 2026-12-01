package com.devpulse.dto.response;

import com.devpulse.entity.enums.IssueStatus;
import com.devpulse.entity.enums.IssueType;
import com.devpulse.entity.enums.Priority;
import com.devpulse.entity.enums.Severity;

import java.time.Instant;
import java.time.LocalDate;

public record IssueResponse(
    Long id,
    Long projectId,
    String projectKey,
    Long repositoryId,
    String repositoryName,
    Long reporterId,
    String reporterUsername,
    Long assigneeId,
    String assigneeUsername,
    Long resolvedById,
    String resolvedByUsername,
    String issueKey,
    String title,
    String description,
    IssueType issueType,
    IssueStatus status,
    Priority priority,
    Severity severity,
    String resolutionNotes,
    Instant resolvedAt,
    LocalDate dueDate,
    long ageDays,
    boolean overdue,
    Double resolutionHours,
    Integer externalIssueNumber,
    String externalUrl,
    Instant createdAt,
    Instant updatedAt
) {
}
