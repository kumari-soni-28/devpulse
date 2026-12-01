package com.devpulse.mapper;

import com.devpulse.dto.response.IssueHistoryResponse;
import com.devpulse.dto.response.IssueResponse;
import com.devpulse.entity.Issue;
import com.devpulse.entity.IssueHistory;
import com.devpulse.entity.enums.IssueStatus;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;

@Component
public class IssueMapper {

    public IssueResponse toResponse(Issue issue) {
        Instant created = issue.getCreatedAt();
        Instant endPoint = issue.getResolvedAt() != null ? issue.getResolvedAt() : Instant.now();
        long ageDays = created != null ? Math.max(0L, Duration.between(created, endPoint).toDays()) : 0L;

        boolean resolved = issue.getStatus() == IssueStatus.RESOLVED || issue.getStatus() == IssueStatus.CLOSED;
        boolean overdue = !resolved && issue.getDueDate() != null && issue.getDueDate().isBefore(LocalDate.now());

        Double resolutionHours = (created != null && issue.getResolvedAt() != null)
            ? Math.round((Duration.between(created, issue.getResolvedAt()).toMinutes() / 60.0) * 100.0) / 100.0
            : null;

        return new IssueResponse(
            issue.getId(),
            issue.getProject().getId(),
            issue.getProject().getProjectKey(),
            issue.getRepository() != null ? issue.getRepository().getId() : null,
            issue.getRepository() != null ? issue.getRepository().getName() : null,
            issue.getReporter().getId(),
            issue.getReporter().getUsername(),
            issue.getAssignee() != null ? issue.getAssignee().getId() : null,
            issue.getAssignee() != null ? issue.getAssignee().getUsername() : null,
            issue.getResolvedBy() != null ? issue.getResolvedBy().getId() : null,
            issue.getResolvedBy() != null ? issue.getResolvedBy().getUsername() : null,
            issue.getIssueKey(),
            issue.getTitle(),
            issue.getDescription(),
            issue.getIssueType(),
            issue.getStatus(),
            issue.getPriority(),
            issue.getSeverity(),
            issue.getResolutionNotes(),
            issue.getResolvedAt(),
            issue.getDueDate(),
            ageDays,
            overdue,
            resolutionHours,
            issue.getExternalIssueNumber(),
            issue.getExternalUrl(),
            issue.getCreatedAt(),
            issue.getUpdatedAt()
        );
    }

    public IssueHistoryResponse toHistoryResponse(IssueHistory history) {
        return new IssueHistoryResponse(
            history.getId(),
            history.getIssue().getId(),
            history.getChangedBy() != null ? history.getChangedBy().getId() : null,
            history.getChangedBy() != null ? history.getChangedBy().getUsername() : null,
            history.getEventType(),
            history.getFieldName(),
            history.getFromValue(),
            history.getToValue(),
            history.getNotes(),
            history.getCreatedAt()
        );
    }
}
