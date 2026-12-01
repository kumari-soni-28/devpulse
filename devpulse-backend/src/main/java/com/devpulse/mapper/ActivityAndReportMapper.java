package com.devpulse.mapper;

import com.devpulse.dto.response.ActivityLogResponse;
import com.devpulse.dto.response.ReportResponse;
import com.devpulse.entity.ActivityLog;
import com.devpulse.entity.Report;
import org.springframework.stereotype.Component;

@Component
public class ActivityAndReportMapper {

    public ActivityLogResponse toActivityResponse(ActivityLog log) {
        return new ActivityLogResponse(
            log.getId(),
            log.getProject() != null ? log.getProject().getId() : null,
            log.getUser() != null ? log.getUser().getId() : null,
            log.getUser() != null ? log.getUser().getUsername() : null,
            log.getEntityType(),
            log.getEntityId(),
            log.getAction(),
            log.getDescription(),
            log.getMetadataJson(),
            log.getCreatedAt()
        );
    }

    public ReportResponse toReportResponse(Report report) {
        return new ReportResponse(
            report.getId(),
            report.getProject().getId(),
            report.getProject().getProjectKey(),
            report.getGeneratedBy().getId(),
            report.getGeneratedBy().getUsername(),
            report.getTitle(),
            report.getReportType(),
            report.getPeriodStart(),
            report.getPeriodEnd(),
            report.getTotalCommits(),
            report.getTotalPullRequests(),
            report.getMergedPullRequests(),
            report.getOpenIssuesCount(),
            report.getResolvedIssuesCount(),
            report.getCompletedTasksCount(),
            report.getOverdueTasksCount(),
            report.getSummaryJson(),
            report.getGeneratedAt()
        );
    }
}
