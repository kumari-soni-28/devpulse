package com.devpulse.service;

import com.devpulse.dto.response.ActivityLogResponse;
import com.devpulse.dto.response.DashboardSummaryResponse;
import com.devpulse.entity.*;
import com.devpulse.entity.enums.IssueStatus;
import com.devpulse.entity.enums.PullRequestState;
import com.devpulse.entity.enums.TaskStatus;
import com.devpulse.mapper.ActivityAndReportMapper;
import com.devpulse.repository.*;
import org.springframework.beans.factory.annotation.Autowired;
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
            IssueStatus.OPEN, IssueStatus.IN_PROGRESS, IssueStatus.IN_REVIEW, IssueStatus.REOPENED);
    private static final EnumSet<IssueStatus> RESOLVED_STATUSES = EnumSet.of(
            IssueStatus.RESOLVED, IssueStatus.CLOSED);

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
    private final ProjectService projectService;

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
            ProjectHealthService projectHealthService) {
        this(projectRepository, repositoryEntityRepository, commitRepository, pullRequestRepository,
            issueRepository, taskRepository, userRepository, activityLogRepository, activityMapper,
            projectHealthService, null);
    }

    @Autowired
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
            ProjectHealthService projectHealthService,
            ProjectService projectService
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
        this.projectService = projectService;
    }

    @Transactional(readOnly = true)
    public DashboardSummaryResponse getSummary(Long projectId) {
        LocalDate today = LocalDate.now();
        List<Long> targetScopeIds = null;
        if (projectService != null) {
            if (projectId != null) {
                projectService.verifyProjectMemberAccess(projectService.findProjectOrThrow(projectId));
                targetScopeIds = List.of(projectId);
            } else {
                List<Long> accessible = projectService.getAccessibleProjectIdsForCurrentUser();
                if (accessible != null) {
                    if (accessible.isEmpty()) {
                        return emptyDashboardSummary(today);
                    }
                    targetScopeIds = accessible;
                }
            }
        } else if (projectId != null) {
            targetScopeIds = List.of(projectId);
        }

        List<Long> queryProjectArgs = targetScopeIds == null ? Collections.singletonList((Long) null) : targetScopeIds;
        List<Project> projects;
        if (projectId != null) {
            projects = projectRepository.findById(projectId).map(List::of).orElse(List.of());
        } else if (targetScopeIds != null) {
            projects = projectRepository.findAllById(targetScopeIds);
        } else {
            projects = projectRepository.findAll();
        }

        long totalRepositories = 0;
        long totalCommits = 0;
        long openPrs = 0;
        long mergedPrs = 0;
        long openIssues = 0;
        long resolvedIssues = 0;
        long totalTasks = 0;
        long completedTasks = 0;
        long overdueTasks = 0;

        Instant sixMonthsAgo = YearMonth.from(today).minusMonths(5).atDay(1).atStartOfDay(ZoneOffset.UTC).toInstant();
        List<Object[]> commitStats = new ArrayList<>();
        List<Object[]> prDates = new ArrayList<>();
        List<Object[]> prProjections = new ArrayList<>();
        List<Object[]> issueProjections = new ArrayList<>();

        for (Long pidArg : queryProjectArgs) {
            totalRepositories += repositoryEntityRepository.countByOptionalProjectId(pidArg);
            totalCommits += commitRepository.countByOptionalProjectId(pidArg);
            for (Object[] row : pullRequestRepository.countGroupedByState(pidArg)) {
                PullRequestState state = (PullRequestState) row[0];
                long count = ((Number) row[1]).longValue();
                if (state == PullRequestState.OPEN || state == PullRequestState.DRAFT) {
                    openPrs += count;
                } else if (state == PullRequestState.MERGED) {
                    mergedPrs += count;
                }
            }
            for (Object[] row : issueRepository.countGroupedByStatus(pidArg)) {
                IssueStatus status = (IssueStatus) row[0];
                long count = ((Number) row[1]).longValue();
                if (OPEN_STATUSES.contains(status)) {
                    openIssues += count;
                } else if (RESOLVED_STATUSES.contains(status)) {
                    resolvedIssues += count;
                }
            }
            for (Object[] row : taskRepository.countGroupedByStatus(pidArg)) {
                TaskStatus status = (TaskStatus) row[0];
                long count = ((Number) row[1]).longValue();
                totalTasks += count;
                if (status == TaskStatus.DONE) {
                    completedTasks += count;
                }
            }
            overdueTasks += taskRepository.countOverdue(pidArg, today);
            commitStats.addAll(safeList(commitRepository.findCommitStatsSince(pidArg, sixMonthsAgo)));
            prDates.addAll(safeList(pullRequestRepository.findPrDatesSince(pidArg, sixMonthsAgo)));
            prProjections.addAll(safeList(pullRequestRepository.findPrAnalyticsProjections(pidArg)));
            issueProjections.addAll(safeList(issueRepository.findIssueAnalyticsProjections(pidArg)));
        }

        List<Instant> commitTimestamps = commitStats.stream()
                .map(row -> (Instant) row[0])
                .toList();

        List<DashboardSummaryResponse.WeeklyCommitPoint> weeklyCommits = buildWeeklyCommits(commitStats, today);
        List<DashboardSummaryResponse.MonthlyActivityPoint> monthlyActivity = buildMonthlyActivity(commitTimestamps,
                prDates, issueProjections, today);
        List<DashboardSummaryResponse.IssueTrendPoint> issueTrend = buildIssueTrend(issueProjections, today);
        List<DashboardSummaryResponse.DeveloperComparisonPoint> developerComparison =
            buildDeveloperComparison(queryProjectArgs, issueProjections, prProjections);
        List<DashboardSummaryResponse.ProjectProgressPoint> projectProgress = buildProjectProgress(projects);

        var prCycleStats = PrTelemetryCalculator.computeCycleTimeAnalytics(prProjections, today, Instant.now());
        var prReviewStats = PrTelemetryCalculator.computeReviewStatistics(prProjections);

        int healthScore = projectProgress.isEmpty() ? 0
                : (int) Math.round(projectProgress.stream()
                        .mapToInt(DashboardSummaryResponse.ProjectProgressPoint::healthScore).average().orElse(0.0));

        final List<Long> finalActivityScope = targetScopeIds;
        List<ActivityLogResponse> recentActivity = activityLogRepository
            .findAll((root, query, cb) -> {
                if (projectId != null) {
                    return cb.equal(root.get("project").get("id"), projectId);
                }
                if (finalActivityScope != null) {
                    return root.get("project").get("id").in(finalActivityScope);
                }
                return cb.conjunction();
            }, PageRequest.of(0, 12, Sort.by(Sort.Direction.DESC, "createdAt")))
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
                recentActivity,
                prCycleStats.avgCycleTimeHours(),
                prReviewStats.avgReviewCommentsPerPr(),
                prReviewStats.reviewedPrRatePercent());
    }

    private List<DashboardSummaryResponse.WeeklyCommitPoint> buildWeeklyCommits(List<Object[]> commitStats,
            LocalDate today) {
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
            points.add(
                    new DashboardSummaryResponse.WeeklyCommitPoint(weekStart.format(fmt), count, additions, deletions));
        }
        return points;
    }

    private List<DashboardSummaryResponse.MonthlyActivityPoint> buildMonthlyActivity(
            List<Instant> commitTimestamps,
            List<Object[]> prDates,
            List<Object[]> issueProjections,
            LocalDate today) {
        List<DashboardSummaryResponse.MonthlyActivityPoint> points = new ArrayList<>();
        DateTimeFormatter fmt = DateTimeFormatter.ofPattern("MMM yy");
        YearMonth current = YearMonth.from(today);

        for (int i = 5; i >= 0; i--) {
            YearMonth ym = current.minusMonths(i);
            Instant start = ym.atDay(1).atStartOfDay(ZoneOffset.UTC).toInstant();
            Instant end = ym.plusMonths(1).atDay(1).atStartOfDay(ZoneOffset.UTC).toInstant();

            long cCount = commitTimestamps.stream().filter(ts -> ts != null && !ts.isBefore(start) && ts.isBefore(end))
                    .count();
            long prCount = prDates.stream()
                    .filter(p -> p[0] != null && !((Instant) p[0]).isBefore(start) && ((Instant) p[0]).isBefore(end))
                    .count();
            long resolvedCount = issueProjections.stream()
                    .filter(iss -> iss[1] != null && !((Instant) iss[1]).isBefore(start)
                            && ((Instant) iss[1]).isBefore(end))
                    .count();

            points.add(
                    new DashboardSummaryResponse.MonthlyActivityPoint(ym.format(fmt), cCount, prCount, resolvedCount));
        }
        return points;
    }

    private List<DashboardSummaryResponse.IssueTrendPoint> buildIssueTrend(List<Object[]> issueProjections,
            LocalDate today) {
        List<DashboardSummaryResponse.IssueTrendPoint> points = new ArrayList<>();
        DateTimeFormatter fmt = DateTimeFormatter.ofPattern("MMM d");

        for (int i = 7; i >= 0; i--) {
            LocalDate startDay = today.minusWeeks(i).minusDays(6);
            LocalDate endDay = startDay.plusDays(7);
            Instant start = startDay.atStartOfDay(ZoneOffset.UTC).toInstant();
            Instant end = endDay.atStartOfDay(ZoneOffset.UTC).toInstant();

            long opened = issueProjections.stream()
                    .filter(iss -> iss[0] != null && !((Instant) iss[0]).isBefore(start)
                            && ((Instant) iss[0]).isBefore(end))
                    .count();
            long resolved = issueProjections.stream()
                    .filter(iss -> iss[1] != null && !((Instant) iss[1]).isBefore(start)
                            && ((Instant) iss[1]).isBefore(end))
                    .count();

            points.add(new DashboardSummaryResponse.IssueTrendPoint(endDay.minusDays(1).format(fmt), opened, resolved));
        }
        return points;
    }

    private List<DashboardSummaryResponse.DeveloperComparisonPoint> buildDeveloperComparison(
            List<Long> queryProjectArgs,
            List<Object[]> issueProjections,
            List<Object[]> prProjections) {
        Instant epoch = Instant.EPOCH;
        Map<Long, long[]> commitStatsByUser = new HashMap<>();
        Map<Long, Long> mergedPrsByUser = new HashMap<>();
        Map<Long, long[]> taskStatsByUser = new HashMap<>();

        for (Long pidArg : queryProjectArgs) {
            for (Object[] row : commitRepository.aggregateDeveloperCommitsSince(pidArg, epoch)) {
                long uid = ((Number) row[0]).longValue();
                long[] acc = commitStatsByUser.computeIfAbsent(uid, k -> new long[]{0L, 0L, 0L});
                acc[0] += ((Number) row[1]).longValue();
                acc[1] += ((Number) row[2]).longValue();
                acc[2] += ((Number) row[3]).longValue();
            }
            for (Object[] row : pullRequestRepository.aggregateDeveloperPrsSince(pidArg, epoch)) {
                if (row[1] == PullRequestState.MERGED) {
                    mergedPrsByUser.merge(((Number) row[0]).longValue(), ((Number) row[2]).longValue(), Long::sum);
                }
            }
            for (Object[] row : taskRepository.findCompletedTaskProjectionsSince(pidArg, epoch)) {
                Long uid = ((Number) row[0]).longValue();
                LocalDate dueDate = (LocalDate) row[1];
                Instant completedAt = (Instant) row[2];
                long[] arr = taskStatsByUser.computeIfAbsent(uid, k -> new long[2]);
                arr[0]++;
                if (dueDate == null || !completedAt.atZone(ZoneOffset.UTC).toLocalDate().isAfter(dueDate)) {
                    arr[1]++;
                }
            }
        }
        Map<Long, Long> reviewCommentsByUser = PrTelemetryCalculator.aggregateReviewCommentsByAuthor(prProjections,
                epoch);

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

        List<User> users = userRepository.findAll();
        List<DashboardSummaryResponse.DeveloperComparisonPoint> rows = new ArrayList<>();
        for (User user : users) {
            long uid = user.getId();
            long[] cStats = commitStatsByUser.getOrDefault(uid, new long[] { 0L, 0L, 0L });
            long cCount = cStats[0];
            long linesAdded = cStats[1];
            long linesDeleted = cStats[2];
            long mergedPrs = mergedPrsByUser.getOrDefault(uid, 0L);
            long resolvedIss = resolvedByUser.getOrDefault(uid, 0L);
            long[] tStats = taskStatsByUser.getOrDefault(uid, new long[] { 0L, 0L });
            long doneTasks = tStats[0];
            double onTimeRate = doneTasks == 0 ? 0.0 : ((double) tStats[1] * 100.0 / doneTasks);
            long reviewComments = reviewCommentsByUser.getOrDefault(uid, 0L);

            if (cCount + mergedPrs + resolvedIss + doneTasks + reviewComments == 0 && users.size() > 6) {
                continue;
            }
            int score = ProductivityScoreCalculator.compute(
                    cCount, linesAdded, linesDeleted, mergedPrs, resolvedIss, doneTasks, onTimeRate, reviewComments);
            rows.add(new DashboardSummaryResponse.DeveloperComparisonPoint(
                    uid, user.getUsername(), user.getFullName(), cCount, mergedPrs, resolvedIss, doneTasks, score));
        }
        rows.sort((a, b) -> Integer.compare(b.productivityScore(), a.productivityScore()));
        return rows.stream().limit(8).toList();
    }

    private DashboardSummaryResponse emptyDashboardSummary(LocalDate today) {
        return new DashboardSummaryResponse(
            0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0,
            buildWeeklyCommits(List.of(), today),
            buildMonthlyActivity(List.of(), List.of(), List.of(), today),
            buildIssueTrend(List.of(), today),
            List.of(),
            List.of(),
            List.of(),
            0.0, 0.0, 0.0
        );
    }

    private <T> List<T> safeList(List<T> list) {
        return list != null ? list : List.of();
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
                if (OPEN_STATUSES.contains(status))
                    openIss += count;
                else if (RESOLVED_STATUSES.contains(status))
                    resolvedIss += count;
            }

            long totalIss = openIss + resolvedIss;
            int completion = totalTasks == 0
                    ? (totalIss == 0 ? 0 : (int) Math.round((double) resolvedIss * 100.0 / totalIss))
                    : (int) Math.round((double) doneTasks * 100.0 / totalTasks);

            int health = projectHealthService.evaluateProjectHealth(pid).score();
            result.add(new DashboardSummaryResponse.ProjectProgressPoint(
                    pid, p.getProjectKey(), p.getName(), p.getStatus().name(),
                    totalTasks, doneTasks, openIss, resolvedIss, completion, health));
        }
        return result;
    }
}
