package com.devpulse.service;

import com.devpulse.dto.request.ReportGenerateRequest;
import com.devpulse.dto.response.PagedResponse;
import com.devpulse.dto.response.ReportResponse;
import com.devpulse.entity.*;
import com.devpulse.entity.enums.IssueStatus;
import com.devpulse.entity.enums.PullRequestState;
import com.devpulse.entity.enums.TaskStatus;
import com.devpulse.exception.BadRequestException;
import com.devpulse.exception.ResourceNotFoundException;
import com.devpulse.mapper.ActivityAndReportMapper;
import com.devpulse.repository.*;
import com.devpulse.security.SecurityUtils;
import com.devpulse.service.report.PdfReportGenerator;
import com.devpulse.service.report.ReportDatasetService;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.*;

@Service
public class ReportService {

    private static final EnumSet<IssueStatus> OPEN_ISSUE_STATUSES = EnumSet.of(
        IssueStatus.OPEN, IssueStatus.IN_PROGRESS, IssueStatus.IN_REVIEW, IssueStatus.REOPENED
    );
    private static final EnumSet<IssueStatus> RESOLVED_ISSUE_STATUSES = EnumSet.of(
        IssueStatus.RESOLVED, IssueStatus.CLOSED
    );

    private final ReportRepository reportRepository;
    private final CommitRepository commitRepository;
    private final PullRequestRepository pullRequestRepository;
    private final IssueRepository issueRepository;
    private final TaskRepository taskRepository;
    private final RepositoryEntityRepository repositoryEntityRepository;
    private final ProjectService projectService;
    private final UserService userService;
    private final ProjectHealthService projectHealthService;
    private final ActivityLogService activityLogService;
    private final ActivityAndReportMapper mapper;
    private final ObjectMapper objectMapper;
    private final ReportDatasetService reportDatasetService;

    public ReportService(
            ReportRepository reportRepository,
            CommitRepository commitRepository,
            PullRequestRepository pullRequestRepository,
            IssueRepository issueRepository,
            TaskRepository taskRepository,
            RepositoryEntityRepository repositoryEntityRepository,
            ProjectService projectService,
            UserService userService,
            ProjectHealthService projectHealthService,
            ActivityLogService activityLogService,
            ActivityAndReportMapper mapper,
            ObjectMapper objectMapper
    ) {
        this(reportRepository, commitRepository, pullRequestRepository, issueRepository,
            taskRepository, repositoryEntityRepository, projectService, userService,
            projectHealthService, activityLogService, mapper, objectMapper, null);
    }

    @Autowired
    public ReportService(
            ReportRepository reportRepository,
            CommitRepository commitRepository,
            PullRequestRepository pullRequestRepository,
            IssueRepository issueRepository,
            TaskRepository taskRepository,
            RepositoryEntityRepository repositoryEntityRepository,
            ProjectService projectService,
            UserService userService,
            ProjectHealthService projectHealthService,
            ActivityLogService activityLogService,
            ActivityAndReportMapper mapper,
            ObjectMapper objectMapper,
            ReportDatasetService reportDatasetService
    ) {
        this.reportRepository = reportRepository;
        this.commitRepository = commitRepository;
        this.pullRequestRepository = pullRequestRepository;
        this.issueRepository = issueRepository;
        this.taskRepository = taskRepository;
        this.repositoryEntityRepository = repositoryEntityRepository;
        this.projectService = projectService;
        this.userService = userService;
        this.projectHealthService = projectHealthService;
        this.activityLogService = activityLogService;
        this.mapper = mapper;
        this.objectMapper = objectMapper;
        this.reportDatasetService = reportDatasetService;
    }

    @Transactional
    public ReportResponse generateReport(ReportGenerateRequest request) {
        if (request.periodEnd().isBefore(request.periodStart())) {
            throw new BadRequestException("Report periodEnd cannot be before periodStart");
        }

        Project project = projectService.findProjectOrThrow(request.projectId());
        projectService.verifyProjectManagementAccess(project);
        User actor = userService.findUserOrThrow(SecurityUtils.getCurrentUserId());

        Instant startInstant = request.periodStart().atStartOfDay(ZoneOffset.UTC).toInstant();
        Instant endInstant = request.periodEnd().plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant().minusMillis(1);

        int totalCommits = (int) commitRepository.countByRepositoryProjectIdAndCommittedAtBetween(
            project.getId(), startInstant, endInstant);
        int totalPrs = (int) pullRequestRepository.countByRepositoryProjectIdAndCreatedAtBetween(
            project.getId(), startInstant, endInstant);
        int mergedPrs = (int) pullRequestRepository.countByRepositoryProjectIdAndStateAndMergedAtBetween(
            project.getId(), PullRequestState.MERGED, startInstant, endInstant);
        int openIssues = (int) issueRepository.countByProjectIdAndStatusIn(project.getId(), OPEN_ISSUE_STATUSES);
        int resolvedIssues = (int) issueRepository.countByProjectIdAndStatusInAndResolvedAtBetween(
            project.getId(), RESOLVED_ISSUE_STATUSES, startInstant, endInstant);
        int completedTasks = (int) taskRepository.countByProjectIdAndStatusAndCompletedAtBetween(
            project.getId(), TaskStatus.DONE, startInstant, endInstant);
        int overdueTasks = (int) taskRepository.countByProjectIdAndDueDateBeforeAndStatusNot(
            project.getId(), LocalDate.now(), TaskStatus.DONE);

        List<Repository> repos = repositoryEntityRepository.findByProjectId(project.getId());
        List<Commit> commits = commitRepository.findByRepositoryProjectId(project.getId());
        List<PullRequest> prs = pullRequestRepository.findByRepositoryProjectId(project.getId());
        List<Issue> issues = issueRepository.findByProjectId(project.getId());
        List<Task> tasks = taskRepository.findByProjectId(project.getId());

        int healthScore = projectHealthService.computeForData(repos, commits, prs, issues, tasks).score();

        Report report = new Report();
        report.setProject(project);
        report.setGeneratedBy(actor);
        report.setTitle(request.title().trim());
        report.setReportType(request.reportType());
        report.setPeriodStart(request.periodStart());
        report.setPeriodEnd(request.periodEnd());
        report.setTotalCommits(totalCommits);
        report.setTotalPullRequests(totalPrs);
        report.setMergedPullRequests(mergedPrs);
        report.setOpenIssuesCount(openIssues);
        report.setResolvedIssuesCount(resolvedIssues);
        report.setCompletedTasksCount(completedTasks);
        report.setOverdueTasksCount(overdueTasks);
        report.setSummaryJson(buildSummaryJson(
            project, request, totalCommits, totalPrs, mergedPrs, openIssues, resolvedIssues,
            completedTasks, overdueTasks, healthScore, repos, commits, prs, issues
        ));
        report.setGeneratedAt(Instant.now());

        Report saved = reportRepository.save(report);
        activityLogService.record(project, actor, "REPORT", saved.getId(), "REPORT_GENERATED",
            "Generated " + saved.getReportType() + " report '" + saved.getTitle() + "'", null);

        return mapper.toReportResponse(saved);
    }

    @Transactional(readOnly = true)
    public PagedResponse<ReportResponse> getReportsByProject(Long projectId, Pageable pageable) {
        Project project = projectService.findProjectOrThrow(projectId);
        projectService.verifyProjectMemberAccess(project);
        Page<Report> page = reportRepository.findByProjectId(projectId, pageable);
        return PagedResponse.from(page, mapper::toReportResponse);
    }

    @Transactional(readOnly = true)
    public ReportResponse getReportById(Long id) {
        Report report = findReportOrThrow(id);
        projectService.verifyProjectMemberAccess(report.getProject());
        return mapper.toReportResponse(report);
    }

    @Transactional(readOnly = true)
    public String exportReportAsCsv(Long id) {
        Report report = findReportOrThrow(id);
        projectService.verifyProjectMemberAccess(report.getProject());
        Project project = report.getProject();
        Instant startInstant = report.getPeriodStart().atStartOfDay(ZoneOffset.UTC).toInstant();
        Instant endInstant = report.getPeriodEnd().plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant().minusMillis(1);

        List<Repository> repos = repositoryEntityRepository.findByProjectId(project.getId());
        List<Commit> commits = commitRepository.findByRepositoryProjectId(project.getId()).stream()
            .filter(c -> isWithinPeriod(c.getCommittedAt(), startInstant, endInstant))
            .toList();
        List<PullRequest> prs = pullRequestRepository.findByRepositoryProjectId(project.getId()).stream()
            .filter(p -> isWithinPeriod(p.getCreatedAt(), startInstant, endInstant)
                || isWithinPeriod(p.getMergedAt(), startInstant, endInstant))
            .toList();
        List<Issue> issues = issueRepository.findByProjectId(project.getId()).stream()
            .filter(iss -> isWithinPeriod(iss.getCreatedAt(), startInstant, endInstant)
                || isWithinPeriod(iss.getResolvedAt(), startInstant, endInstant))
            .toList();

        StringBuilder sb = new StringBuilder();
        sb.append("Section,Item,Metric1,Metric2,Metric3,Metric4,Details\n");
        appendCsvRow(sb, "REPORT_SUMMARY", report.getTitle(),
            "Project:" + project.getProjectKey(),
            "Type:" + report.getReportType(),
            "Period:" + report.getPeriodStart() + " to " + report.getPeriodEnd(),
            "GeneratedBy:" + report.getGeneratedBy().getUsername(),
            "Commits=" + report.getTotalCommits() + "; PRs=" + report.getTotalPullRequests()
                + "; MergedPRs=" + report.getMergedPullRequests() + "; OpenIssues=" + report.getOpenIssuesCount()
                + "; ResolvedIssues=" + report.getResolvedIssuesCount() + "; CompletedTasks=" + report.getCompletedTasksCount()
                + "; OverdueTasks=" + report.getOverdueTasksCount());

        for (Repository repo : repos) {
            long rCommits = commits.stream().filter(c -> c.getRepository().getId().equals(repo.getId())).count();
            long rPrs = prs.stream().filter(p -> p.getRepository().getId().equals(repo.getId())).count();
            long rMerged = prs.stream().filter(p -> p.getRepository().getId().equals(repo.getId()) && p.getState() == PullRequestState.MERGED).count();
            appendCsvRow(sb, "REPOSITORY", repo.getFullName(),
                "Language:" + (repo.getPrimaryLanguage() != null ? repo.getPrimaryLanguage() : "N/A"),
                "Commits:" + rCommits,
                "PRs:" + rPrs + " (Merged:" + rMerged + ")",
                "Stars:" + repo.getStarsCount(),
                "SyncStatus=" + repo.getSyncStatus());
        }

        for (Issue issue : issues) {
            double resHours = (issue.getCreatedAt() != null && issue.getResolvedAt() != null)
                ? Math.round((Duration.between(issue.getCreatedAt(), issue.getResolvedAt()).toMinutes() / 60.0) * 100.0) / 100.0
                : 0.0;
            appendCsvRow(sb, "ISSUE", issue.getIssueKey(),
                issue.getTitle(),
                "Status:" + issue.getStatus(),
                "Priority:" + issue.getPriority(),
                "Assignee:" + (issue.getAssignee() != null ? issue.getAssignee().getUsername() : "Unassigned"),
                "ResolutionHours=" + resHours);
        }

        return sb.toString();
    }

    @Transactional(readOnly = true)
    public byte[] exportReportAsPdf(Long id) {
        Report report = findReportOrThrow(id);
        projectService.verifyProjectMemberAccess(report.getProject());
        if (reportDatasetService != null) {
            return reportDatasetService.exportPersistedPdf(report);
        }
        return new PdfReportGenerator().generatePdf(new com.devpulse.dto.response.ReportPreviewResponse(
            report.getTitle(),
            report.getReportType(),
            report.getProject().getId(),
            report.getProject().getProjectKey(),
            report.getProject().getName(),
            null,
            null,
            report.getPeriodStart(),
            report.getPeriodEnd(),
            report.getGeneratedBy().getUsername(),
            report.getGeneratedAt(),
            List.of(
                new com.devpulse.dto.response.ReportPreviewResponse.MetricCard("Commits", String.valueOf(report.getTotalCommits())),
                new com.devpulse.dto.response.ReportPreviewResponse.MetricCard("Pull Requests", String.valueOf(report.getTotalPullRequests())),
                new com.devpulse.dto.response.ReportPreviewResponse.MetricCard("Open Issues", String.valueOf(report.getOpenIssuesCount())),
                new com.devpulse.dto.response.ReportPreviewResponse.MetricCard("Tasks Done", String.valueOf(report.getCompletedTasksCount()))
            ),
            List.of(),
            List.of("Metric", "Value"),
            List.of(
                List.of("Merged Pull Requests", String.valueOf(report.getMergedPullRequests())),
                List.of("Resolved Issues", String.valueOf(report.getResolvedIssuesCount())),
                List.of("Overdue Tasks", String.valueOf(report.getOverdueTasksCount()))
            ),
            false,
            3
        ));
    }

    private boolean isWithinPeriod(Instant timestamp, Instant startInstant, Instant endInstant) {
        return timestamp != null && !timestamp.isBefore(startInstant) && !timestamp.isAfter(endInstant);
    }

    private Report findReportOrThrow(Long id) {
        return reportRepository.findById(id)
            .orElseThrow(() -> new ResourceNotFoundException("Report not found with id: " + id));
    }

    private void appendCsvRow(StringBuilder sb, String... cols) {
        for (int i = 0; i < cols.length; i++) {
            if (i > 0) sb.append(',');
            sb.append(escapeCsv(cols[i]));
        }
        sb.append('\n');
    }

    private String escapeCsv(String value) {
        if (value == null) return "";
        String sanitized = value;
        // Neutralize CSV formula injection for spreadsheet applications
        if (!sanitized.isEmpty() && "=+-@".indexOf(sanitized.charAt(0)) >= 0) {
            sanitized = "'" + sanitized;
        }
        if (sanitized.contains(",") || sanitized.contains("\"") || sanitized.contains("\n")) {
            return "\"" + sanitized.replace("\"", "\"\"") + "\"";
        }
        return sanitized;
    }

    private String buildSummaryJson(
            Project project,
            ReportGenerateRequest request,
            int totalCommits,
            int totalPrs,
            int mergedPrs,
            int openIssues,
            int resolvedIssues,
            int completedTasks,
            int overdueTasks,
            int healthScore,
            List<Repository> repos,
            List<Commit> commits,
            List<PullRequest> prs,
            List<Issue> issues
    ) {
        double prMergeRate = totalPrs == 0 ? 0.0 : (double) mergedPrs * 100.0 / totalPrs;
        double avgIssueResHours = issues.stream()
            .filter(i -> i.getCreatedAt() != null && i.getResolvedAt() != null)
            .mapToDouble(i -> Math.max(0.5, Duration.between(i.getCreatedAt(), i.getResolvedAt()).toMinutes() / 60.0))
            .average()
            .orElse(0.0);

        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("projectKey", project.getProjectKey());
        summary.put("reportType", request.reportType().name());
        summary.put("healthScore", healthScore);
        summary.put("totalCommits", totalCommits);
        summary.put("totalPullRequests", totalPrs);
        summary.put("mergedPullRequests", mergedPrs);
        summary.put("prMergeRatePercent", Math.round(prMergeRate * 100.0) / 100.0);
        summary.put("openIssuesCount", openIssues);
        summary.put("resolvedIssuesCount", resolvedIssues);
        summary.put("avgIssueResolutionHours", Math.round(avgIssueResHours * 100.0) / 100.0);
        summary.put("completedTasksCount", completedTasks);
        summary.put("overdueTasksCount", overdueTasks);
        summary.put("connectedRepositoriesCount", repos.size());

        try {
            return objectMapper.writeValueAsString(summary);
        } catch (JsonProcessingException ex) {
            return "{}";
        }
    }
}
