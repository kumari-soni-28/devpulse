package com.devpulse.service.report;

import com.devpulse.config.AppProperties;
import com.devpulse.dto.response.*;
import com.devpulse.entity.*;
import com.devpulse.entity.enums.*;
import com.devpulse.exception.BadRequestException;
import com.devpulse.exception.ForbiddenOperationException;
import com.devpulse.repository.*;
import com.devpulse.security.SecurityUtils;
import com.devpulse.service.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.*;

@Service
public class ReportDatasetService {

    private static final int MAX_DATE_RANGE_DAYS = 365;
    private static final EnumSet<IssueStatus> OPEN_ISSUE_STATUSES = EnumSet.of(
        IssueStatus.OPEN, IssueStatus.IN_PROGRESS, IssueStatus.IN_REVIEW, IssueStatus.REOPENED
    );
    private static final EnumSet<IssueStatus> RESOLVED_ISSUE_STATUSES = EnumSet.of(
        IssueStatus.RESOLVED, IssueStatus.CLOSED
    );

    private final ProjectService projectService;
    private final UserService userService;
    private final AnalyticsService analyticsService;
    private final WorkloadService workloadService;
    private final SprintService sprintService;
    private final CodeQualityService codeQualityService;
    private final ProjectHealthService projectHealthService;
    private final RepositoryEntityRepository repositoryEntityRepository;
    private final CommitRepository commitRepository;
    private final PullRequestRepository pullRequestRepository;
    private final IssueRepository issueRepository;
    private final TaskRepository taskRepository;
    private final PdfReportGenerator pdfReportGenerator;
    private final AppProperties appProperties;

    public ReportDatasetService(
            ProjectService projectService,
            UserService userService,
            AnalyticsService analyticsService,
            WorkloadService workloadService,
            SprintService sprintService,
            CodeQualityService codeQualityService,
            ProjectHealthService projectHealthService,
            RepositoryEntityRepository repositoryEntityRepository,
            CommitRepository commitRepository,
            PullRequestRepository pullRequestRepository,
            IssueRepository issueRepository,
            TaskRepository taskRepository,
            PdfReportGenerator pdfReportGenerator,
            AppProperties appProperties
    ) {
        this.projectService = projectService;
        this.userService = userService;
        this.analyticsService = analyticsService;
        this.workloadService = workloadService;
        this.sprintService = sprintService;
        this.codeQualityService = codeQualityService;
        this.projectHealthService = projectHealthService;
        this.repositoryEntityRepository = repositoryEntityRepository;
        this.commitRepository = commitRepository;
        this.pullRequestRepository = pullRequestRepository;
        this.issueRepository = issueRepository;
        this.taskRepository = taskRepository;
        this.pdfReportGenerator = pdfReportGenerator;
        this.appProperties = appProperties;
    }

    @Transactional(readOnly = true)
    public ReportPreviewResponse buildPreview(
            Long projectId,
            ReportType reportType,
            LocalDate periodStart,
            LocalDate periodEnd,
            Long developerId,
            String titleOverride
    ) {
        if (projectId == null) {
            throw new BadRequestException("Project ID is required for report preview and export");
        }
        LocalDate end = periodEnd != null ? periodEnd : LocalDate.now();
        LocalDate start = periodStart != null ? periodStart : end.minusDays(30);
        if (end.isBefore(start)) {
            throw new BadRequestException("Report periodEnd cannot be before periodStart");
        }
        if (ChronoUnit.DAYS.between(start, end) > MAX_DATE_RANGE_DAYS) {
            throw new BadRequestException("Report period cannot exceed " + MAX_DATE_RANGE_DAYS + " days");
        }

        Project project = projectService.findProjectOrThrow(projectId);
        projectService.verifyProjectMemberAccess(project);

        if (developerId != null && !SecurityUtils.hasRole("ADMIN") && !SecurityUtils.hasRole("PROJECT_MANAGER")
                && !developerId.equals(SecurityUtils.getCurrentUserId())) {
            throw new ForbiddenOperationException("Developers may only export personal developer-filtered reports for their own account.");
        }

        String developerName = null;
        if (developerId != null) {
            User dev = userService.findUserOrThrow(developerId);
            developerName = dev.getFullName() + " (@" + dev.getUsername() + ")";
        }

        ReportType type = reportType != null ? reportType : ReportType.WEEKLY_PROJECT;
        String generatedBy = SecurityUtils.getCurrentUsername();
        String title = StringUtils.hasText(titleOverride)
            ? titleOverride.trim()
            : project.getProjectKey() + " - " + formatTypeLabel(type);
        int maxRows = Math.max(25, appProperties.getReports().getMaxRowsPerExport());

        return switch (type) {
            case DEVELOPER_PRODUCTIVITY -> buildDeveloperProductivity(
                project, type, title, start, end, developerId, developerName, generatedBy, maxRows);
            case TEAM_WORKLOAD -> buildTeamWorkload(
                project, type, title, start, end, developerId, developerName, generatedBy, maxRows);
            case SPRINT_PERFORMANCE, SPRINT_SUMMARY -> buildSprintPerformance(
                project, type, title, start, end, developerId, developerName, generatedBy, maxRows);
            case CODE_QUALITY -> buildCodeQuality(
                project, type, title, start, end, developerId, developerName, generatedBy, maxRows);
            case PROJECT_HEALTH -> buildProjectHealth(
                project, type, title, start, end, developerId, developerName, generatedBy, maxRows);
            default -> buildProjectAnalytics(
                project, type, title, start, end, developerId, developerName, generatedBy, maxRows);
        };
    }

    public byte[] exportPdf(ReportPreviewResponse preview) {
        return pdfReportGenerator.generatePdf(preview);
    }

    public byte[] exportPersistedPdf(Report report) {
        ReportPreviewResponse preview = buildPreview(
            report.getProject().getId(),
            report.getReportType(),
            report.getPeriodStart(),
            report.getPeriodEnd(),
            null,
            report.getTitle()
        );
        return pdfReportGenerator.generatePdf(preview);
    }

    public byte[] exportCsv(ReportPreviewResponse preview) {
        StringBuilder sb = new StringBuilder();
        appendCsvRow(sb, "Section", "Key", "Value", "Detail_1", "Detail_2", "Detail_3");
        appendCsvRow(sb, "REPORT_META", preview.title(),
            "Project:" + preview.projectKey(),
            "Type:" + preview.reportType().name(),
            "Period:" + preview.periodStart() + " to " + preview.periodEnd(),
            "Developer:" + (preview.developerName() != null ? preview.developerName() : "All"));

        if (preview.summaryMetrics() != null) {
            for (ReportPreviewResponse.MetricCard metric : preview.summaryMetrics()) {
                appendCsvRow(sb, "SUMMARY_METRIC", metric.label(), metric.value(), "", "", "");
            }
        }

        sb.append('\n');
        appendCsvRow(sb, preview.tableHeaders().toArray(String[]::new));
        if (preview.tableRows().isEmpty()) {
            appendCsvRow(sb, "No matching records found for selected filters");
        } else {
            for (List<String> row : preview.tableRows()) {
                appendCsvRow(sb, row.toArray(String[]::new));
            }
        }
        return sb.toString().getBytes(StandardCharsets.UTF_8);
    }

    private ReportPreviewResponse buildProjectAnalytics(
            Project project, ReportType type, String title, LocalDate start, LocalDate end,
            Long developerId, String developerName, String generatedBy, int maxRows
    ) {
        Instant startInst = start.atStartOfDay(ZoneOffset.UTC).toInstant();
        Instant endInst = end.plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant().minusMillis(1);

        List<Repository> repos = repositoryEntityRepository.findByProjectId(project.getId());
        List<Commit> commits = commitRepository.findByRepositoryProjectId(project.getId()).stream()
            .filter(c -> isWithin(c.getCommittedAt(), startInst, endInst))
            .filter(c -> developerId == null || (c.getAuthor() != null && developerId.equals(c.getAuthor().getId())))
            .toList();
        List<PullRequest> prs = pullRequestRepository.findByRepositoryProjectId(project.getId()).stream()
            .filter(p -> isWithin(p.getCreatedAt(), startInst, endInst) || isWithin(p.getMergedAt(), startInst, endInst))
            .filter(p -> developerId == null || (p.getAuthor() != null && developerId.equals(p.getAuthor().getId())))
            .toList();
        List<Issue> issues = issueRepository.findByProjectId(project.getId()).stream()
            .filter(i -> isWithin(i.getCreatedAt(), startInst, endInst) || isWithin(i.getResolvedAt(), startInst, endInst))
            .filter(i -> developerId == null || (i.getAssignee() != null && developerId.equals(i.getAssignee().getId())))
            .toList();
        List<Task> tasks = taskRepository.findByProjectId(project.getId()).stream()
            .filter(t -> developerId == null || (t.getAssignee() != null && developerId.equals(t.getAssignee().getId())))
            .toList();

        long mergedPrs = prs.stream().filter(p -> p.getState() == PullRequestState.MERGED).count();
        long openIssues = issues.stream().filter(i -> OPEN_ISSUE_STATUSES.contains(i.getStatus())).count();
        long resolvedIssues = issues.stream().filter(i -> RESOLVED_ISSUE_STATUSES.contains(i.getStatus())).count();
        long completedTasks = tasks.stream().filter(t -> t.getStatus() == TaskStatus.DONE).count();
        long overdueTasks = tasks.stream()
            .filter(t -> t.getStatus() != TaskStatus.DONE && t.getDueDate() != null && t.getDueDate().isBefore(LocalDate.now()))
            .count();

        List<ReportPreviewResponse.MetricCard> cards = List.of(
            new ReportPreviewResponse.MetricCard("Commits", String.valueOf(commits.size())),
            new ReportPreviewResponse.MetricCard("Pull Requests", prs.size() + " (" + mergedPrs + " merged)"),
            new ReportPreviewResponse.MetricCard("Open Issues", String.valueOf(openIssues)),
            new ReportPreviewResponse.MetricCard("Resolved Issues", String.valueOf(resolvedIssues)),
            new ReportPreviewResponse.MetricCard("Tasks Done", String.valueOf(completedTasks)),
            new ReportPreviewResponse.MetricCard("Overdue Tasks", String.valueOf(overdueTasks)),
            new ReportPreviewResponse.MetricCard("Repositories", String.valueOf(repos.size())),
            new ReportPreviewResponse.MetricCard("PR Merge Rate",
                prs.isEmpty() ? "0%" : Math.round((mergedPrs * 100.0) / prs.size()) + "%")
        );

        List<ReportPreviewResponse.ChartBarItem> bars = new ArrayList<>();
        for (Repository repo : repos) {
            long rCommits = commits.stream().filter(c -> c.getRepository().getId().equals(repo.getId())).count();
            bars.add(new ReportPreviewResponse.ChartBarItem(repo.getName(), rCommits, rCommits + " commits"));
        }

        List<String> headers = List.of("Category", "Identifier", "Summary", "Status / Priority", "Owner", "Timestamp / Detail");
        List<List<String>> allRows = new ArrayList<>();
        for (Repository repo : repos) {
            long rCommits = commits.stream().filter(c -> c.getRepository().getId().equals(repo.getId())).count();
            long rPrs = prs.stream().filter(p -> p.getRepository().getId().equals(repo.getId())).count();
            allRows.add(List.of(
                "REPOSITORY",
                repo.getFullName(),
                repo.getPrimaryLanguage() != null ? repo.getPrimaryLanguage() : "N/A",
                String.valueOf(repo.getSyncStatus()),
                "Stars: " + repo.getStarsCount(),
                rCommits + " commits / " + rPrs + " PRs"
            ));
        }
        for (Issue issue : issues) {
            double resHours = (issue.getCreatedAt() != null && issue.getResolvedAt() != null)
                ? Math.round((Duration.between(issue.getCreatedAt(), issue.getResolvedAt()).toMinutes() / 60.0) * 10.0) / 10.0
                : 0.0;
            allRows.add(List.of(
                "ISSUE",
                issue.getIssueKey(),
                issue.getTitle(),
                issue.getStatus() + " / " + issue.getPriority(),
                issue.getAssignee() != null ? issue.getAssignee().getUsername() : "Unassigned",
                resHours > 0 ? resHours + "h resolution" : "Open"
            ));
        }

        return cappedResponse(title, type, project, developerId, developerName, start, end, generatedBy, cards, bars, headers, allRows, maxRows);
    }

    private ReportPreviewResponse buildDeveloperProductivity(
            Project project, ReportType type, String title, LocalDate start, LocalDate end,
            Long developerId, String developerName, String generatedBy, int maxRows
    ) {
        int days = (int) Math.max(7, Math.min(180, ChronoUnit.DAYS.between(start, end) + 1));
        DeveloperAnalyticsResponse analytics = analyticsService.getDeveloperAnalytics(project.getId(), days);

        List<DeveloperAnalyticsResponse.DeveloperMetric> devs = analytics.developers().stream()
            .filter(d -> developerId == null || developerId.equals(d.userId()))
            .toList();

        long totalCommits = devs.stream().mapToLong(DeveloperAnalyticsResponse.DeveloperMetric::commitsCount).sum();
        long totalMerged = devs.stream().mapToLong(DeveloperAnalyticsResponse.DeveloperMetric::pullRequestsMerged).sum();
        long totalResolved = devs.stream().mapToLong(DeveloperAnalyticsResponse.DeveloperMetric::issuesResolved).sum();
        double avgScore = devs.stream().mapToInt(DeveloperAnalyticsResponse.DeveloperMetric::productivityScore).average().orElse(0.0);

        List<ReportPreviewResponse.MetricCard> cards = List.of(
            new ReportPreviewResponse.MetricCard("Contributors", String.valueOf(devs.size())),
            new ReportPreviewResponse.MetricCard("Avg Score", Math.round(avgScore) + " / 100"),
            new ReportPreviewResponse.MetricCard("Commits", String.valueOf(totalCommits)),
            new ReportPreviewResponse.MetricCard("Merged PRs", String.valueOf(totalMerged)),
            new ReportPreviewResponse.MetricCard("Issues Resolved", String.valueOf(totalResolved)),
            new ReportPreviewResponse.MetricCard("Window", days + " days")
        );

        List<ReportPreviewResponse.ChartBarItem> bars = devs.stream()
            .sorted(Comparator.comparingInt(DeveloperAnalyticsResponse.DeveloperMetric::productivityScore).reversed())
            .limit(8)
            .map(d -> new ReportPreviewResponse.ChartBarItem(
                d.fullName() != null ? d.fullName() : d.username(),
                d.productivityScore(),
                d.productivityScore() + " pts"
            ))
            .toList();

        List<String> headers = List.of("Developer", "Username", "Commits", "PRs Merged", "Issues Resolved", "On-Time %", "Score");
        List<List<String>> allRows = devs.stream()
            .map(d -> List.of(
                d.fullName() != null ? d.fullName() : d.username(),
                "@" + d.username(),
                String.valueOf(d.commitsCount()),
                d.pullRequestsMerged() + "/" + d.pullRequestsOpened(),
                String.valueOf(d.issuesResolved()),
                Math.round(d.onTimeTaskRatePercent()) + "%",
                String.valueOf(d.productivityScore())
            ))
            .toList();

        return cappedResponse(title, type, project, developerId, developerName, start, end, generatedBy, cards, bars, headers, allRows, maxRows);
    }

    private ReportPreviewResponse buildTeamWorkload(
            Project project, ReportType type, String title, LocalDate start, LocalDate end,
            Long developerId, String developerName, String generatedBy, int maxRows
    ) {
        TeamWorkloadSummaryResponse workload = workloadService.getWorkloadSummary(project.getId(), developerId, null, null, null);

        List<ReportPreviewResponse.MetricCard> cards = List.of(
            new ReportPreviewResponse.MetricCard("Developers", String.valueOf(workload.totalDevelopers())),
            new ReportPreviewResponse.MetricCard("Assigned Tasks", String.valueOf(workload.totalAssignedTasks())),
            new ReportPreviewResponse.MetricCard("Unassigned", String.valueOf(workload.unassignedTasksCount())),
            new ReportPreviewResponse.MetricCard("Overloaded", String.valueOf(workload.overloadedCount())),
            new ReportPreviewResponse.MetricCard("Balanced", String.valueOf(workload.balancedCount())),
            new ReportPreviewResponse.MetricCard("Completion %", Math.round(workload.overallCompletionPercentage()) + "%")
        );

        List<ReportPreviewResponse.ChartBarItem> bars = workload.developers().stream()
            .limit(8)
            .map(d -> new ReportPreviewResponse.ChartBarItem(
                d.fullName(),
                d.activeTasks(),
                d.activeTasks() + " active (" + d.workloadLevel() + ")"
            ))
            .toList();

        List<String> headers = List.of("Developer", "Status", "Active Tasks", "Pending", "In Progress", "Completed", "Overdue", "Completion %");
        List<List<String>> allRows = workload.developers().stream()
            .map(d -> List.of(
                d.fullName() + " (@" + d.username() + ")",
                d.workloadLevel().name(),
                String.valueOf(d.activeTasks()),
                String.valueOf(d.pendingTasks()),
                String.valueOf(d.inProgressTasks()),
                String.valueOf(d.completedTasks()),
                String.valueOf(d.overdueTasks()),
                Math.round(d.completionPercentage()) + "%"
            ))
            .toList();

        return cappedResponse(title, type, project, developerId, developerName, start, end, generatedBy, cards, bars, headers, allRows, maxRows);
    }

    private ReportPreviewResponse buildSprintPerformance(
            Project project, ReportType type, String title, LocalDate start, LocalDate end,
            Long developerId, String developerName, String generatedBy, int maxRows
    ) {
        List<SprintResponse> sprints = sprintService.getSprints(project.getId(), null);

        long activeCount = sprints.stream().filter(s -> s.status() == SprintStatus.ACTIVE).count();
        long completedCount = sprints.stream().filter(s -> s.status() == SprintStatus.COMPLETED).count();
        long totalTasks = sprints.stream().mapToLong(SprintResponse::totalTasks).sum();
        long completedTasks = sprints.stream().mapToLong(SprintResponse::completedTasks).sum();
        double avgCompletion = sprints.stream().mapToDouble(SprintResponse::completionPercentage).average().orElse(0.0);

        List<ReportPreviewResponse.MetricCard> cards = List.of(
            new ReportPreviewResponse.MetricCard("Total Sprints", String.valueOf(sprints.size())),
            new ReportPreviewResponse.MetricCard("Active", String.valueOf(activeCount)),
            new ReportPreviewResponse.MetricCard("Completed", String.valueOf(completedCount)),
            new ReportPreviewResponse.MetricCard("Sprint Tasks", completedTasks + " / " + totalTasks),
            new ReportPreviewResponse.MetricCard("Avg Completion", Math.round(avgCompletion) + "%")
        );

        List<ReportPreviewResponse.ChartBarItem> bars = sprints.stream()
            .limit(8)
            .map(s -> new ReportPreviewResponse.ChartBarItem(
                s.name(),
                s.completionPercentage(),
                Math.round(s.completionPercentage()) + "%"
            ))
            .toList();

        List<String> headers = List.of("Sprint", "Status", "Window", "Total Tasks", "Completed", "Remaining", "Est. Hours", "Completion %");
        List<List<String>> allRows = sprints.stream()
            .map(s -> List.of(
                s.name(),
                s.status().name(),
                s.startDate() + " -> " + s.endDate(),
                String.valueOf(s.totalTasks()),
                String.valueOf(s.completedTasks()),
                String.valueOf(s.remainingTasks()),
                s.completedEstimatedHours() + "/" + s.totalEstimatedHours() + "h",
                Math.round(s.completionPercentage()) + "%"
            ))
            .toList();

        return cappedResponse(title, type, project, developerId, developerName, start, end, generatedBy, cards, bars, headers, allRows, maxRows);
    }

    private ReportPreviewResponse buildCodeQuality(
            Project project, ReportType type, String title, LocalDate start, LocalDate end,
            Long developerId, String developerName, String generatedBy, int maxRows
    ) {
        CodeQualityDashboardResponse quality = codeQualityService.getQualityDashboard(
            project.getId(), null, null, null, start, end, "WEEKLY"
        );

        List<ReportPreviewResponse.MetricCard> cards = List.of(
            new ReportPreviewResponse.MetricCard("Quality Score",
                quality.overallQualityScore() != null ? String.format(Locale.ROOT, "%.1f", quality.overallQualityScore()) : "N/A"),
            new ReportPreviewResponse.MetricCard("Quality Gate",
                quality.qualityGateStatus() != null ? quality.qualityGateStatus().name() : "N/A"),
            new ReportPreviewResponse.MetricCard("Total Issues", String.valueOf(quality.totalCodeIssues())),
            new ReportPreviewResponse.MetricCard("Bugs / Vulns", quality.bugsCount() + " / " + quality.vulnerabilitiesCount()),
            new ReportPreviewResponse.MetricCard("Code Smells", String.valueOf(quality.codeSmellsCount())),
            new ReportPreviewResponse.MetricCard("Coverage %",
                quality.testCoveragePercentage() != null ? String.format(Locale.ROOT, "%.1f%%", quality.testCoveragePercentage()) : "N/A"),
            new ReportPreviewResponse.MetricCard("Duplication %",
                quality.duplicationPercentage() != null ? String.format(Locale.ROOT, "%.1f%%", quality.duplicationPercentage()) : "N/A"),
            new ReportPreviewResponse.MetricCard("Tech Debt (min)", String.valueOf(quality.technicalDebtMinutes()))
        );

        List<ReportPreviewResponse.ChartBarItem> bars = quality.repositoryComparison().stream()
            .limit(8)
            .map(r -> new ReportPreviewResponse.ChartBarItem(
                r.repositoryName(),
                r.qualityScore() != null ? r.qualityScore() : 0.0,
                r.qualityScore() != null ? String.format(Locale.ROOT, "%.1f", r.qualityScore()) : "N/A"
            ))
            .toList();

        List<String> headers = List.of("Repository", "Language", "Score", "Gate", "Bugs", "Vulns", "Smells", "Debt (min)");
        List<List<String>> allRows = quality.repositoryComparison().stream()
            .map(r -> List.of(
                r.repositoryName(),
                r.language() != null ? r.language() : "N/A",
                r.qualityScore() != null ? String.format(Locale.ROOT, "%.1f", r.qualityScore()) : "N/A",
                r.qualityGateStatus() != null ? r.qualityGateStatus().name() : "N/A",
                String.valueOf(r.bugs()),
                String.valueOf(r.vulnerabilities()),
                String.valueOf(r.codeSmells()),
                String.valueOf(r.technicalDebtMinutes())
            ))
            .toList();

        return cappedResponse(title, type, project, developerId, developerName, start, end, generatedBy, cards, bars, headers, allRows, maxRows);
    }

    private ReportPreviewResponse buildProjectHealth(
            Project project, ReportType type, String title, LocalDate start, LocalDate end,
            Long developerId, String developerName, String generatedBy, int maxRows
    ) {
        ProjectHealthResponse health = projectHealthService.evaluateProjectHealthAuthorized(project.getId());

        List<ReportPreviewResponse.MetricCard> cards = List.of(
            new ReportPreviewResponse.MetricCard("Health Score", health.score() + " / 100"),
            new ReportPreviewResponse.MetricCard("Status", health.healthStatus()),
            new ReportPreviewResponse.MetricCard("Dimensions", String.valueOf(health.contributions().size())),
            new ReportPreviewResponse.MetricCard("Recommendations", String.valueOf(health.recommendations().size()))
        );

        List<ReportPreviewResponse.ChartBarItem> bars = health.contributions().stream()
            .limit(8)
            .map(c -> new ReportPreviewResponse.ChartBarItem(
                c.label(),
                c.normalizedScore() != null ? c.normalizedScore() : 0.0,
                c.normalizedScore() != null ? Math.round(c.normalizedScore()) + "/100" : "N/A"
            ))
            .toList();

        List<String> headers = List.of("Health Dimension", "Raw Value", "Score", "Weight %", "Contribution", "Explanation");
        List<List<String>> allRows = health.contributions().stream()
            .map(c -> List.of(
                c.label(),
                c.rawValue() != null ? c.rawValue() : "-",
                c.normalizedScore() != null ? String.valueOf(Math.round(c.normalizedScore())) : "N/A",
                c.weightPercent() + "%",
                String.format(Locale.ROOT, "%.1f", c.weightedContribution()),
                c.explanation() != null ? c.explanation() : "-"
            ))
            .toList();

        return cappedResponse(title, type, project, developerId, developerName, start, end, generatedBy, cards, bars, headers, allRows, maxRows);
    }

    private ReportPreviewResponse cappedResponse(
            String title,
            ReportType type,
            Project project,
            Long developerId,
            String developerName,
            LocalDate start,
            LocalDate end,
            String generatedBy,
            List<ReportPreviewResponse.MetricCard> cards,
            List<ReportPreviewResponse.ChartBarItem> bars,
            List<String> headers,
            List<List<String>> allRows,
            int maxRows
    ) {
        int total = allRows.size();
        boolean truncated = total > maxRows;
        List<List<String>> rows = truncated ? allRows.subList(0, maxRows) : allRows;
        return new ReportPreviewResponse(
            title,
            type,
            project.getId(),
            project.getProjectKey(),
            project.getName(),
            developerId,
            developerName,
            start,
            end,
            generatedBy,
            Instant.now(),
            cards,
            bars,
            headers,
            rows,
            truncated,
            total
        );
    }

    private boolean isWithin(Instant ts, Instant start, Instant end) {
        return ts != null && !ts.isBefore(start) && !ts.isAfter(end);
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
        if (!sanitized.isEmpty() && "=+-@\t\r".indexOf(sanitized.charAt(0)) >= 0) {
            sanitized = "'" + sanitized;
        }
        if (sanitized.contains(",") || sanitized.contains("\"") || sanitized.contains("\n") || sanitized.contains("\r")) {
            return "\"" + sanitized.replace("\"", "\"\"") + "\"";
        }
        return sanitized;
    }

    private String formatTypeLabel(ReportType type) {
        return type.name().replace('_', ' ');
    }
}
