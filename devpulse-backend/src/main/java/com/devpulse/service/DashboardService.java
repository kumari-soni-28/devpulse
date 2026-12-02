package com.devpulse.service;

import com.devpulse.dto.response.ActivityLogResponse;
import com.devpulse.dto.response.DashboardSummaryResponse;
import com.devpulse.entity.*;
import com.devpulse.entity.enums.IssueStatus;
import com.devpulse.entity.enums.PullRequestState;
import com.devpulse.entity.enums.TaskStatus;
import com.devpulse.mapper.ActivityAndReportMapper;
import com.devpulse.repository.*;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.*;

@Service
public class DashboardService {

    private static final EnumSet<IssueStatus> OPEN_STATUSES = EnumSet.of(
        IssueStatus.OPEN, IssueStatus.IN_PROGRESS, IssueStatus.IN_REVIEW, IssueStatus.REOPENED
    );
    private static final EnumSet<IssueStatus> RESOLVED_STATUSES = EnumSet.of(
        IssueStatus.RESOLVED, IssueStatus.CLOSED
    );

    private final ProjectRepository projectRepository;
    private final RepositoryEntityRepository repositoryEntityRepository;
    private final CommitRepository commitRepository;
    private final PullRequestRepository pullRequestRepository;
    private final IssueRepository issueRepository;
    private final TaskRepository taskRepository;
    private final UserRepository userRepository;
    private final ActivityLogRepository activityLogRepository;
    private final ActivityAndReportMapper activityMapper;
    private final ProjectHealthService projectHealthService;

    public DashboardService(
            ProjectRepository projectRepository,
            RepositoryEntityRepository repositoryEntityRepository,
            CommitRepository commitRepository,
            PullRequestRepository pullRequestRepository,
            IssueRepository issueRepository,
            TaskRepository taskRepository,
            UserRepository userRepository,
            ActivityLogRepository activityLogRepository,
            ActivityAndReportMapper activityMapper,
            ProjectHealthService projectHealthService
    ) {
        this.projectRepository = projectRepository;
        this.repositoryEntityRepository = repositoryEntityRepository;
        this.commitRepository = commitRepository;
        this.pullRequestRepository = pullRequestRepository;
        this.issueRepository = issueRepository;
        this.taskRepository = taskRepository;
        this.userRepository = userRepository;
        this.activityLogRepository = activityLogRepository;
        this.activityMapper = activityMapper;
        this.projectHealthService = projectHealthService;
    }

    @Transactional(readOnly = true)
    public DashboardSummaryResponse getSummary(Long projectId) {
        List<Project> projects = projectId != null
            ? projectRepository.findById(projectId).map(List::of).orElse(List.of())
            : projectRepository.findAll();

        long totalRepositories = repositoryEntityRepository.countByOptionalProjectId(projectId);

        long totalCommits = commitRepository.countByOptionalProjectId(projectId);

        long openPrs = 0;
        long mergedPrs = 0;
        for (Object[] row : pullRequestRepository.countGroupedByState(projectId)) {
            PullRequestState state = (PullRequestState) row[0];
            long count = ((Number) row[1]).longValue();
            if (state == PullRequestState.OPEN || state == PullRequestState.DRAFT) {
                openPrs += count;
            } else if (state == PullRequestState.MERGED) {
                mergedPrs += count;
            }
        }

        long openIssues = 0;
        long resolvedIssues = 0;
        for (Object[] row : issueRepository.countGroupedByStatus(projectId)) {
            IssueStatus status = (IssueStatus) row[0];
            long count = ((Number) row[1]).longValue();
            if (OPEN_STATUSES.contains(status)) {
                openIssues += count;
            } else if (RESOLVED_STATUSES.contains(status)) {
                resolvedIssues += count;
            }
        }

        long totalTasks = 0;
        long completedTasks = 0;
        for (Object[] row : taskRepository.countGroupedByStatus(projectId)) {
            TaskStatus status = (TaskStatus) row[0];
            long count = ((Number) row[1]).longValue();
            totalTasks += count;
            if (status == TaskStatus.DONE) {
                completedTasks += count;
            }
        }
        LocalDate today = LocalDate.now();
        long overdueTasks = taskRepository.countOverdue(projectId, today);

        Instant sixMonthsAgo = YearMonth.from(today).minusMonths(5).atDay(1).atStartOfDay(ZoneOffset.UTC).toInstant();
        List<Object[]> commitStats = commitRepository.findCommitStatsSince(projectId, sixMonthsAgo);
        List<Instant> commitTimestamps = commitStats.stream()
            .map(row -> (Instant) row[0])
            .toList();
        List<Object[]> prDates = pullRequestRepository.findPrDatesSince(projectId, sixMonthsAgo);
        List<Object[]> issueProjections = issueRepository.findIssueAnalyticsProjections(projectId);

        List<DashboardSummaryResponse.WeeklyCommitPoint> weeklyCommits = buildWeeklyCommits(commitStats, today);
        List<DashboardSummaryResponse.MonthlyActivityPoint> monthlyActivity = buildMonthlyActivity(commitTimestamps, prDates, issueProjections, today);
        List<DashboardSummaryResponse.IssueTrendPoint> issueTrend = buildIssueTrend(issueProjections, today);
        List<DashboardSummaryResponse.DeveloperComparisonPoint> developerComparison = buildDeveloperComparison(projectId, issueProjections);
        List<DashboardSummaryResponse.ProjectProgressPoint> projectProgress = buildProjectProgress(projects);

        int healthScore = projectProgress.isEmpty() ? 0
            : (int) Math.round(projectProgress.stream().mapToInt(DashboardSummaryResponse.ProjectProgressPoint::healthScore).average().orElse(0.0));

        List<ActivityLogResponse> recentActivity = activityLogRepository
            .findAll((root, query, cb) -> projectId != null
                ? cb.equal(root.get("project").get("id"), projectId)
                : cb.conjunction(),
                PageRequest.of(0, 12, Sort.by(Sort.Direction.DESC, "createdAt")))
            .getContent().stream()
            .map(activityMapper::toActivityResponse)
            .toList();

        return new DashboardSummaryResponse(
            projects.size(),
            totalRepositories,
            totalCommits,
            openPrs,
            mergedPrs,
            openIssues,
            resolvedIssues,
            totalTasks,
            completedTasks,
            overdueTasks,
            healthScore,
            weeklyCommits,
            monthlyActivity,
            issueTrend,
            developerComparison,
            projectProgress,
            recentActivity
        );
    }

    private List<DashboardSummaryResponse.WeeklyCommitPoint> buildWeeklyCommits(List<Object[]> commitStats, LocalDate today) {
        List<DashboardSummaryResponse.WeeklyCommitPoint> points = new ArrayList<>();
        DateTimeFormatter fmt = DateTimeFormatter.ofPattern("MMM d");

        for (int i = 7; i >= 0; i--) {
            LocalDate weekStart = today.minusWeeks(i).minusDays(today.getDayOfWeek().getValue() - 1L);
            LocalDate weekEnd = weekStart.plusDays(6);
            Instant start = weekStart.atStartOfDay(ZoneOffset.UTC).toInstant();
            Instant end = weekEnd.plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant();

            long count = 0L;
            long additions = 0L;
            long deletions = 0L;
            for (Object[] row : commitStats) {
                Instant ts = (Instant) row[0];
                if (ts != null && !ts.isBefore(start) && ts.isBefore(end)) {
                    count++;
                    additions += row[1] != null ? ((Number) row[1]).longValue() : 0L;
                    deletions += row[2] != null ? ((Number) row[2]).longValue() : 0L;
                }
            }
            points.add(new DashboardSummaryResponse.WeeklyCommitPoint(weekStart.format(fmt), count, additions, deletions));
        }
        return points;
    }

    private List<DashboardSummaryResponse.MonthlyActivityPoint> buildMonthlyActivity(
            List<Instant> commitTimestamps,
            List<Object[]> prDates,
            List<Object[]> issueProjections,
            LocalDate today
    ) {
        List<DashboardSummaryResponse.MonthlyActivityPoint> points = new ArrayList<>();
        DateTimeFormatter fmt = DateTimeFormatter.ofPattern("MMM yy");
        YearMonth current = YearMonth.from(today);

        for (int i = 5; i >= 0; i--) {
            YearMonth ym = current.minusMonths(i);
            Instant start = ym.atDay(1).atStartOfDay(ZoneOffset.UTC).toInstant();
            Instant end = ym.plusMonths(1).atDay(1).atStartOfDay(ZoneOffset.UTC).toInstant();

            long cCount = commitTimestamps.stream().filter(ts -> ts != null && !ts.isBefore(start) && ts.isBefore(end)).count();
            long prCount = prDates.stream()
                .filter(p -> p[0] != null && !((Instant) p[0]).isBefore(start) && ((Instant) p[0]).isBefore(end))
                .count();
            long resolvedCount = issueProjections.stream()
                .filter(iss -> iss[1] != null && !((Instant) iss[1]).isBefore(start) && ((Instant) iss[1]).isBefore(end))
                .count();

            points.add(new DashboardSummaryResponse.MonthlyActivityPoint(ym.format(fmt), cCount, prCount, resolvedCount));
        }
        return points;
    }

    private List<DashboardSummaryResponse.IssueTrendPoint> buildIssueTrend(List<Object[]> issueProjections, LocalDate today) {
        List<DashboardSummaryResponse.IssueTrendPoint> points = new ArrayList<>();
        DateTimeFormatter fmt = DateTimeFormatter.ofPattern("MMM d");

        for (int i = 7; i >= 0; i--) {
            LocalDate startDay = today.minusWeeks(i).minusDays(6);
            LocalDate endDay = startDay.plusDays(7);
            Instant start = startDay.atStartOfDay(ZoneOffset.UTC).toInstant();
            Instant end = endDay.atStartOfDay(ZoneOffset.UTC).toInstant();

            long opened = issueProjections.stream()
                .filter(iss -> iss[0] != null && !((Instant) iss[0]).isBefore(start) && ((Instant) iss[0]).isBefore(end))
                .count();
            long resolved = issueProjections.stream()
                .filter(iss -> iss[1] != null && !((Instant) iss[1]).isBefore(start) && ((Instant) iss[1]).isBefore(end))
                .count();

            points.add(new DashboardSummaryResponse.IssueTrendPoint(endDay.minusDays(1).format(fmt), opened, resolved));
        }
        return points;
    }

    private List<DashboardSummaryResponse.DeveloperComparisonPoint> buildDeveloperComparison(
            Long projectId,
            List<Object[]> issueProjections
    ) {
        Instant epoch = Instant.EPOCH;
        Map<Long, Long> commitsByUser = new HashMap<>();
        for (Object[] row : commitRepository.aggregateDeveloperCommitsSince(projectId, epoch)) {
            commitsByUser.put(((Number) row[0]).longValue(), ((Number) row[1]).longValue());
        }

        Map<Long, Long> mergedPrsByUser = new HashMap<>();
        for (Object[] row : pullRequestRepository.aggregateDeveloperPrsSince(projectId, epoch)) {
            if (row[1] == PullRequestState.MERGED) {
                mergedPrsByUser.put(((Number) row[0]).longValue(), ((Number) row[2]).longValue());
            }
        }

        Map<Long, Long> resolvedByUser = new HashMap<>();
        for (Object[] row : issueProjections) {
            IssueStatus status = (IssueStatus) row[2];
            if (RESOLVED_STATUSES.contains(status)) {
                Long uid = row[4] != null ? ((Number) row[4]).longValue()
                    : (row[3] != null ? ((Number) row[3]).longValue() : null);
                if (uid != null) {
                    resolvedByUser.merge(uid, 1L, Long::sum);
                }
            }
        }

        Map<Long, Long> doneTasksByUser = new HashMap<>();
        for (Object[] row : taskRepository.findCompletedTaskProjectionsSince(projectId, epoch)) {
            doneTasksByUser.merge(((Number) row[0]).longValue(), 1L, Long::sum);
        }

        List<User> users = userRepository.findAll();
        List<DashboardSummaryResponse.DeveloperComparisonPoint> rows = new ArrayList<>();
        for (User user : users) {
            long uid = user.getId();
            long cCount = commitsByUser.getOrDefault(uid, 0L);
            long mergedPrs = mergedPrsByUser.getOrDefault(uid, 0L);
            long resolvedIss = resolvedByUser.getOrDefault(uid, 0L);
            long doneTasks = doneTasksByUser.getOrDefault(uid, 0L);

            if (cCount + mergedPrs + resolvedIss + doneTasks == 0 && users.size() > 6) {
                continue;
            }
            int score = (int) Math.min(100, mergedPrs * 18 + resolvedIss * 15 + doneTasks * 12 + Math.min(cCount, 20));
            rows.add(new DashboardSummaryResponse.DeveloperComparisonPoint(
                uid, user.getUsername(), user.getFullName(), cCount, mergedPrs, resolvedIss, doneTasks, score
            ));
        }
        rows.sort((a, b) -> Integer.compare(b.productivityScore(), a.productivityScore()));
        return rows.stream().limit(8).toList();
    }

    private List<DashboardSummaryResponse.ProjectProgressPoint> buildProjectProgress(List<Project> projects) {
        List<DashboardSummaryResponse.ProjectProgressPoint> result = new ArrayList<>();
        for (Project p : projects) {
            Long pid = p.getId();
            long totalTasks = 0;
            long doneTasks = 0;
            for (Object[] row : taskRepository.countGroupedByStatus(pid)) {
                long count = ((Number) row[1]).longValue();
                totalTasks += count;
                if (row[0] == TaskStatus.DONE) {
                    doneTasks += count;
                }
            }

            long openIss = 0;
            long resolvedIss = 0;
            for (Object[] row : issueRepository.countGroupedByStatus(pid)) {
                IssueStatus status = (IssueStatus) row[0];
                long count = ((Number) row[1]).longValue();
                if (OPEN_STATUSES.contains(status)) openIss += count;
                else if (RESOLVED_STATUSES.contains(status)) resolvedIss += count;
            }

            long totalIss = openIss + resolvedIss;
            int completion = totalTasks == 0
                ? (totalIss == 0 ? 0 : (int) Math.round((double) resolvedIss * 100.0 / totalIss))
                : (int) Math.round((double) doneTasks * 100.0 / totalTasks);

            int health = projectHealthService.evaluateProjectHealth(pid).score();
            result.add(new DashboardSummaryResponse.ProjectProgressPoint(
                pid, p.getProjectKey(), p.getName(), p.getStatus().name(),
                totalTasks, doneTasks, openIss, resolvedIss, completion, health
            ));
        }
        return result;
    }
}
