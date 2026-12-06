package com.devpulse.service;

import com.devpulse.dto.response.ActivityLogResponse;
import com.devpulse.dto.response.DeveloperAnalyticsResponse;
import com.devpulse.entity.*;
import com.devpulse.entity.enums.IssueStatus;
import com.devpulse.entity.enums.PullRequestState;
import com.devpulse.entity.enums.TaskStatus;
import com.devpulse.mapper.ActivityAndReportMapper;
import com.devpulse.repository.*;
import com.devpulse.security.SecurityUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.*;

@Service
public class AnalyticsService {

    private static final EnumSet<IssueStatus> OPEN_STATUSES = EnumSet.of(
        IssueStatus.OPEN, IssueStatus.IN_PROGRESS, IssueStatus.IN_REVIEW, IssueStatus.REOPENED
    );
    private static final EnumSet<IssueStatus> RESOLVED_STATUSES = EnumSet.of(
        IssueStatus.RESOLVED, IssueStatus.CLOSED
    );

    private final UserRepository userRepository;
    private final ProjectRepository projectRepository;
    private final RepositoryEntityRepository repositoryEntityRepository;
    private final CommitRepository commitRepository;
    private final PullRequestRepository pullRequestRepository;
    private final IssueRepository issueRepository;
    private final TaskRepository taskRepository;
    private final ActivityLogRepository activityLogRepository;
    private final ActivityAndReportMapper activityMapper;
    private final ProjectHealthService projectHealthService;
    private final ProjectService projectService;

    public AnalyticsService(
            UserRepository userRepository,
            ProjectRepository projectRepository,
            RepositoryEntityRepository repositoryEntityRepository,
            CommitRepository commitRepository,
            PullRequestRepository pullRequestRepository,
            IssueRepository issueRepository,
            TaskRepository taskRepository,
            ActivityLogRepository activityLogRepository,
            ActivityAndReportMapper activityMapper,
            ProjectHealthService projectHealthService
    ) {
        this(userRepository, projectRepository, repositoryEntityRepository, commitRepository,
            pullRequestRepository, issueRepository, taskRepository, activityLogRepository,
            activityMapper, projectHealthService, null);
    }

    @Autowired
    public AnalyticsService(
            UserRepository userRepository,
            ProjectRepository projectRepository,
            RepositoryEntityRepository repositoryEntityRepository,
            CommitRepository commitRepository,
            PullRequestRepository pullRequestRepository,
            IssueRepository issueRepository,
            TaskRepository taskRepository,
            ActivityLogRepository activityLogRepository,
            ActivityAndReportMapper activityMapper,
            ProjectHealthService projectHealthService,
            ProjectService projectService
    ) {
        this.userRepository = userRepository;
        this.projectRepository = projectRepository;
        this.repositoryEntityRepository = repositoryEntityRepository;
        this.commitRepository = commitRepository;
        this.pullRequestRepository = pullRequestRepository;
        this.issueRepository = issueRepository;
        this.taskRepository = taskRepository;
        this.activityLogRepository = activityLogRepository;
        this.activityMapper = activityMapper;
        this.projectHealthService = projectHealthService;
        this.projectService = projectService;
    }

    @Transactional(readOnly = true)
    public DeveloperAnalyticsResponse getDeveloperAnalytics(Long projectId, int days) {
        int safeDays = Math.min(Math.max(days, 7), 180);
        Instant cutoff = Instant.now().minus(Duration.ofDays(safeDays));
        LocalDate today = LocalDate.now();
        Instant sixMonthsAgo = YearMonth.from(today).minusMonths(5).atDay(1).atStartOfDay(ZoneOffset.UTC).toInstant();

        List<Long> targetScopeIds = null;
        boolean pureDeveloperSelfOnly = false;
        Long currentUserId = null;

        if (projectService != null) {
            if (projectId != null) {
                projectService.verifyProjectMemberAccess(projectService.findProjectOrThrow(projectId));
                targetScopeIds = List.of(projectId);
            } else {
                List<Long> accessible = projectService.getAccessibleProjectIdsForCurrentUser();
                if (accessible != null) {
                    if (accessible.isEmpty()) {
                        return emptyAnalyticsResponse(safeDays, today);
                    }
                    targetScopeIds = accessible;
                }
            }
            if (!SecurityUtils.hasRole("ADMIN") && !SecurityUtils.hasRole("PROJECT_MANAGER")) {
                pureDeveloperSelfOnly = true;
                currentUserId = SecurityUtils.getCurrentUserId();
            }
        } else if (projectId != null) {
            targetScopeIds = List.of(projectId);
        }

        List<Long> queryProjectArgs = targetScopeIds == null ? Collections.singletonList((Long) null) : targetScopeIds;

        List<User> users = userRepository.findAll();
        if (pureDeveloperSelfOnly && currentUserId != null) {
            Long selfId = currentUserId;
            users = users.stream().filter(u -> u.getId().equals(selfId)).toList();
        }
        List<Project> projects;
        List<Repository> repositories;
        if (projectId != null) {
            projects = projectRepository.findById(projectId).map(List::of).orElse(List.of());
            repositories = repositoryEntityRepository.findByProjectId(projectId);
        } else if (targetScopeIds != null) {
            projects = projectRepository.findAllById(targetScopeIds);
            repositories = new ArrayList<>();
            for (Long pid : targetScopeIds) {
                repositories.addAll(repositoryEntityRepository.findByProjectId(pid));
            }
        } else {
            projects = projectRepository.findAll();
            repositories = repositoryEntityRepository.findAll();
        }

        Map<Long, long[]> devCommitStats = new HashMap<>();
        Map<Long, long[]> devPrStats = new HashMap<>();
        Map<Long, Long> devAssignedIssues = new HashMap<>();
        Map<Long, Long> devAssignedTasks = new HashMap<>();
        Map<Long, long[]> devCompletedTasks = new HashMap<>();
        List<Object[]> issueProjections = new ArrayList<>();
        List<Object[]> prProjections = new ArrayList<>();
        List<Object[]> commitStats = new ArrayList<>();
        List<Instant> fallbackTimestamps = new ArrayList<>();
        List<Object[]> prDates = new ArrayList<>();
        List<Instant> completedTaskDates = new ArrayList<>();

        for (Long pidArg : queryProjectArgs) {
            for (Object[] row : commitRepository.aggregateDeveloperCommitsSince(pidArg, cutoff)) {
                Long uid = ((Number) row[0]).longValue();
                long[] acc = devCommitStats.computeIfAbsent(uid, k -> new long[]{0L, 0L, 0L});
                acc[0] += ((Number) row[1]).longValue();
                acc[1] += ((Number) row[2]).longValue();
                acc[2] += ((Number) row[3]).longValue();
            }
            for (Object[] row : pullRequestRepository.aggregateDeveloperPrsSince(pidArg, cutoff)) {
                Long uid = ((Number) row[0]).longValue();
                PullRequestState state = (PullRequestState) row[1];
                long count = ((Number) row[2]).longValue();
                long[] arr = devPrStats.computeIfAbsent(uid, k -> new long[2]);
                arr[0] += count;
                if (state == PullRequestState.MERGED) {
                    arr[1] += count;
                }
            }
            for (Object[] row : issueRepository.countAssignedGroupedByDeveloper(pidArg)) {
                devAssignedIssues.merge(((Number) row[0]).longValue(), ((Number) row[1]).longValue(), Long::sum);
            }
            for (Object[] row : taskRepository.countAssignedGroupedByDeveloper(pidArg)) {
                devAssignedTasks.merge(((Number) row[0]).longValue(), ((Number) row[1]).longValue(), Long::sum);
            }
            for (Object[] row : taskRepository.findCompletedTaskProjectionsSince(pidArg, cutoff)) {
                Long uid = ((Number) row[0]).longValue();
                LocalDate dueDate = (LocalDate) row[1];
                Instant completedAt = (Instant) row[2];
                long[] arr = devCompletedTasks.computeIfAbsent(uid, k -> new long[2]);
                arr[0]++;
                if (dueDate == null || !completedAt.atZone(ZoneOffset.UTC).toLocalDate().isAfter(dueDate)) {
                    arr[1]++;
                }
            }
            issueProjections.addAll(safeList(issueRepository.findIssueAnalyticsProjections(pidArg)));
            prProjections.addAll(safeList(pullRequestRepository.findPrAnalyticsProjections(pidArg)));
            List<Object[]> statsPart = commitRepository.findCommitStatsSince(pidArg, sixMonthsAgo);
            if (statsPart != null && !statsPart.isEmpty()) {
                commitStats.addAll(statsPart);
            } else {
                fallbackTimestamps.addAll(safeList(commitRepository.findCommitTimestampsSince(pidArg, sixMonthsAgo)));
            }
            prDates.addAll(safeList(pullRequestRepository.findPrDatesSince(pidArg, sixMonthsAgo)));
            completedTaskDates.addAll(safeList(taskRepository.findCompletedTaskDatesSince(pidArg, sixMonthsAgo)));
        }

        Map<Long, List<Double>> devResolutionHours = new HashMap<>();
        List<Double> allResolvedDurations = new ArrayList<>();
        for (Object[] row : issueProjections) {
            Instant created = (Instant) row[0];
            Instant resolved = (Instant) row[1];
            IssueStatus status = (IssueStatus) row[2];
            Long assigneeId = row[3] != null ? ((Number) row[3]).longValue() : null;
            Long resolvedById = row[4] != null ? ((Number) row[4]).longValue() : null;
            if (RESOLVED_STATUSES.contains(status) && created != null && resolved != null) {
                double hrs = Math.max(0.5, Duration.between(created, resolved).toMinutes() / 60.0);
                allResolvedDurations.add(hrs);
                if (!resolved.isBefore(cutoff)) {
                    Long creditedUser = resolvedById != null ? resolvedById : assigneeId;
                    if (creditedUser != null) {
                        devResolutionHours.computeIfAbsent(creditedUser, k -> new ArrayList<>()).add(hrs);
                    }
                }
            }
        }

        Map<Long, Long> devReviewComments = PrTelemetryCalculator.aggregateReviewCommentsByAuthor(prProjections, cutoff);
        Map<Long, Double> devAvgPrCycleHours = PrTelemetryCalculator.aggregateAvgCycleHoursByAuthor(prProjections, cutoff);

        List<DeveloperAnalyticsResponse.DeveloperMetric> metrics = new ArrayList<>();
        for (User user : users) {
            Long uid = user.getId();
            long[] cStats = devCommitStats.getOrDefault(uid, new long[]{0, 0, 0});
            long[] pStats = devPrStats.getOrDefault(uid, new long[]{0, 0});
            long totalPrs = pStats[0];
            long mergedPrs = pStats[1];
            double prMergeRate = totalPrs == 0 ? 0.0 : roundTwoDecimals((double) mergedPrs * 100.0 / totalPrs);

            long assignedIssues = devAssignedIssues.getOrDefault(uid, 0L);
            List<Double> resHoursList = devResolutionHours.getOrDefault(uid, List.of());
            double avgResHours = resHoursList.isEmpty() ? 0.0
                : roundTwoDecimals(resHoursList.stream().mapToDouble(Double::doubleValue).average().orElse(0.0));

            long assignedTasks = devAssignedTasks.getOrDefault(uid, 0L);
            long[] tStats = devCompletedTasks.getOrDefault(uid, new long[]{0, 0});
            double onTimeRate = tStats[0] == 0 ? 0.0 : roundTwoDecimals((double) tStats[1] * 100.0 / tStats[0]);
            long reviewComments = devReviewComments.getOrDefault(uid, 0L);
            double avgCycleHours = devAvgPrCycleHours.getOrDefault(uid, 0.0);

            int productivityScore = ProductivityScoreCalculator.compute(
                cStats[0], cStats[1], cStats[2], mergedPrs, resHoursList.size(), tStats[0], onTimeRate, reviewComments
            );

            metrics.add(new DeveloperAnalyticsResponse.DeveloperMetric(
                uid, user.getUsername(), user.getFullName(), user.getJobTitle(), user.getGithubUsername(),
                cStats[0], cStats[1], cStats[2], totalPrs, mergedPrs, prMergeRate,
                assignedIssues, resHoursList.size(), avgResHours, assignedTasks, tStats[0], onTimeRate,
                productivityScore, reviewComments, avgCycleHours
            ));
        }
        metrics.sort((a, b) -> Integer.compare(b.productivityScore(), a.productivityScore()));

        double overallAvgResolutionHours = allResolvedDurations.isEmpty() ? 0.0
            : roundTwoDecimals(allResolvedDurations.stream().mapToDouble(Double::doubleValue).average().orElse(0.0));

        List<Instant> commitTimestamps = !commitStats.isEmpty()
            ? commitStats.stream().map(row -> (Instant) row[0]).toList()
            : fallbackTimestamps;
        if (commitStats.isEmpty() && !fallbackTimestamps.isEmpty()) {
            commitStats = fallbackTimestamps.stream().map(ts -> new Object[]{ts, 0, 0}).toList();
        }

        List<DeveloperAnalyticsResponse.CommitTrendPoint> trend =
            buildCommitTrend(commitTimestamps, prDates, issueProjections, today, Math.min(safeDays, 14));
        List<DeveloperAnalyticsResponse.WeeklyCommitMetric> weeklyCommits = buildWeeklyCommits(commitStats, today);
        List<DeveloperAnalyticsResponse.MonthlyCommitMetric> monthlyCommits = buildMonthlyCommits(commitStats, prDates, today);
        List<DeveloperAnalyticsResponse.PrMergeTrendPoint> prMergeTrends = buildPrMergeTrends(prDates, today);
        List<DeveloperAnalyticsResponse.IssueResolutionTrendPoint> issueResolutionTrends = buildIssueResolutionTrends(issueProjections, today);
        List<DeveloperAnalyticsResponse.ProjectComparisonPoint> projectComparison = buildProjectComparison(projects);
        List<DeveloperAnalyticsResponse.RepositoryActivityPoint> repoHistory = buildRepositoryActivity(queryProjectArgs, repositories);
        DeveloperAnalyticsResponse.PrCycleTimeAnalytics prCycleTimeAnalytics =
            PrTelemetryCalculator.computeCycleTimeAnalytics(prProjections, today, Instant.now());
        DeveloperAnalyticsResponse.PrReviewStatistics prReviewStatistics =
            PrTelemetryCalculator.computeReviewStatistics(prProjections);
        List<DeveloperAnalyticsResponse.ProductivityTrendPoint> weeklyProductivityTrends =
            buildWeeklyProductivityTrends(commitStats, prDates, issueProjections, completedTaskDates, today);
        List<DeveloperAnalyticsResponse.ProductivityTrendPoint> monthlyProductivityTrends =
            buildMonthlyProductivityTrends(commitStats, prDates, issueProjections, completedTaskDates, today);

        final List<Long> finalActivityScope = targetScopeIds;
        List<ActivityLogResponse> teamActivity = activityLogRepository
            .findAll((root, query, cb) -> {
                if (projectId != null) {
                    return cb.equal(root.get("project").get("id"), projectId);
                }
                if (finalActivityScope != null) {
                    return root.get("project").get("id").in(finalActivityScope);
                }
                return cb.conjunction();
            }, PageRequest.of(0, 15, Sort.by(Sort.Direction.DESC, "createdAt")))
            .getContent().stream()
            .map(activityMapper::toActivityResponse)
            .toList();

        return new DeveloperAnalyticsResponse(
            safeDays,
            overallAvgResolutionHours,
            metrics,
            trend,
            weeklyCommits,
            monthlyCommits,
            prMergeTrends,
            issueResolutionTrends,
            projectComparison,
            repoHistory,
            teamActivity,
            prCycleTimeAnalytics,
            prReviewStatistics,
            weeklyProductivityTrends,
            monthlyProductivityTrends
        );
    }

    private List<DeveloperAnalyticsResponse.CommitTrendPoint> buildCommitTrend(
            List<Instant> commitTimestamps,
            List<Object[]> prDates,
            List<Object[]> issueProjections,
            LocalDate today,
            int dayBuckets
    ) {
        List<DeveloperAnalyticsResponse.CommitTrendPoint> points = new ArrayList<>();
        DateTimeFormatter fmt = DateTimeFormatter.ofPattern("MMM d");
        for (int i = dayBuckets - 1; i >= 0; i--) {
            LocalDate date = today.minusDays(i);
            Instant start = date.atStartOfDay(ZoneOffset.UTC).toInstant();
            Instant end = date.plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant();

            long cCount = commitTimestamps.stream().filter(ts -> ts != null && !ts.isBefore(start) && ts.isBefore(end)).count();
            long prCount = prDates.stream()
                .filter(p -> p[0] != null && !((Instant) p[0]).isBefore(start) && ((Instant) p[0]).isBefore(end))
                .count();
            long resolvedCount = issueProjections.stream()
                .filter(iss -> iss[1] != null && !((Instant) iss[1]).isBefore(start) && ((Instant) iss[1]).isBefore(end))
                .count();

            points.add(new DeveloperAnalyticsResponse.CommitTrendPoint(date.format(fmt), cCount, prCount, resolvedCount));
        }
        return points;
    }

    private List<DeveloperAnalyticsResponse.WeeklyCommitMetric> buildWeeklyCommits(List<Object[]> commitStats, LocalDate today) {
        List<DeveloperAnalyticsResponse.WeeklyCommitMetric> points = new ArrayList<>();
        DateTimeFormatter fmt = DateTimeFormatter.ofPattern("MMM d");
        for (int i = 7; i >= 0; i--) {
            LocalDate startDay = today.minusWeeks(i).minusDays(today.getDayOfWeek().getValue() - 1L);
            Instant start = startDay.atStartOfDay(ZoneOffset.UTC).toInstant();
            Instant end = startDay.plusDays(7).atStartOfDay(ZoneOffset.UTC).toInstant();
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
            points.add(new DeveloperAnalyticsResponse.WeeklyCommitMetric(startDay.format(fmt), count, additions, deletions));
        }
        return points;
    }

    private List<DeveloperAnalyticsResponse.MonthlyCommitMetric> buildMonthlyCommits(
            List<Object[]> commitStats,
            List<Object[]> prDates,
            LocalDate today
    ) {
        List<DeveloperAnalyticsResponse.MonthlyCommitMetric> points = new ArrayList<>();
        DateTimeFormatter fmt = DateTimeFormatter.ofPattern("MMM yy");
        YearMonth current = YearMonth.from(today);
        for (int i = 5; i >= 0; i--) {
            YearMonth ym = current.minusMonths(i);
            Instant start = ym.atDay(1).atStartOfDay(ZoneOffset.UTC).toInstant();
            Instant end = ym.plusMonths(1).atDay(1).atStartOfDay(ZoneOffset.UTC).toInstant();
            long cCount = 0L;
            long additions = 0L;
            long deletions = 0L;
            for (Object[] row : commitStats) {
                Instant ts = (Instant) row[0];
                if (ts != null && !ts.isBefore(start) && ts.isBefore(end)) {
                    cCount++;
                    additions += row[1] != null ? ((Number) row[1]).longValue() : 0L;
                    deletions += row[2] != null ? ((Number) row[2]).longValue() : 0L;
                }
            }
            long prCount = prDates.stream()
                .filter(p -> p[0] != null && !((Instant) p[0]).isBefore(start) && ((Instant) p[0]).isBefore(end))
                .count();
            points.add(new DeveloperAnalyticsResponse.MonthlyCommitMetric(ym.format(fmt), cCount, prCount, additions, deletions));
        }
        return points;
    }

    private List<DeveloperAnalyticsResponse.ProductivityTrendPoint> buildWeeklyProductivityTrends(
            List<Object[]> commitStats,
            List<Object[]> prDates,
            List<Object[]> issueProjections,
            List<Instant> completedTaskDates,
            LocalDate today
    ) {
        List<DeveloperAnalyticsResponse.ProductivityTrendPoint> points = new ArrayList<>();
        DateTimeFormatter fmt = DateTimeFormatter.ofPattern("MMM d");
        for (int i = 7; i >= 0; i--) {
            LocalDate startDay = today.minusWeeks(i).minusDays(today.getDayOfWeek().getValue() - 1L);
            Instant start = startDay.atStartOfDay(ZoneOffset.UTC).toInstant();
            Instant end = startDay.plusDays(7).atStartOfDay(ZoneOffset.UTC).toInstant();
            points.add(aggregateProductivityBucket(startDay.format(fmt), start, end, commitStats, prDates, issueProjections, completedTaskDates));
        }
        return points;
    }

    private List<DeveloperAnalyticsResponse.ProductivityTrendPoint> buildMonthlyProductivityTrends(
            List<Object[]> commitStats,
            List<Object[]> prDates,
            List<Object[]> issueProjections,
            List<Instant> completedTaskDates,
            LocalDate today
    ) {
        List<DeveloperAnalyticsResponse.ProductivityTrendPoint> points = new ArrayList<>();
        DateTimeFormatter fmt = DateTimeFormatter.ofPattern("MMM yy");
        YearMonth current = YearMonth.from(today);
        for (int i = 5; i >= 0; i--) {
            YearMonth ym = current.minusMonths(i);
            Instant start = ym.atDay(1).atStartOfDay(ZoneOffset.UTC).toInstant();
            Instant end = ym.plusMonths(1).atDay(1).atStartOfDay(ZoneOffset.UTC).toInstant();
            points.add(aggregateProductivityBucket(ym.format(fmt), start, end, commitStats, prDates, issueProjections, completedTaskDates));
        }
        return points;
    }

    private DeveloperAnalyticsResponse.ProductivityTrendPoint aggregateProductivityBucket(
            String label,
            Instant start,
            Instant end,
            List<Object[]> commitStats,
            List<Object[]> prDates,
            List<Object[]> issueProjections,
            List<Instant> completedTaskDates
    ) {
        long commits = 0L;
        long additions = 0L;
        long deletions = 0L;
        for (Object[] row : commitStats) {
            Instant ts = (Instant) row[0];
            if (ts != null && !ts.isBefore(start) && ts.isBefore(end)) {
                commits++;
                additions += row[1] != null ? ((Number) row[1]).longValue() : 0L;
                deletions += row[2] != null ? ((Number) row[2]).longValue() : 0L;
            }
        }
        long mergedPrs = prDates.stream()
            .filter(p -> p[1] != null && !((Instant) p[1]).isBefore(start) && ((Instant) p[1]).isBefore(end))
            .count();
        long resolvedIssues = issueProjections.stream()
            .filter(iss -> iss[1] != null && !((Instant) iss[1]).isBefore(start) && ((Instant) iss[1]).isBefore(end))
            .count();
        long completedTasks = completedTaskDates.stream()
            .filter(ts -> ts != null && !ts.isBefore(start) && ts.isBefore(end))
            .count();

        int score = ProductivityScoreCalculator.compute(
            commits, additions, deletions, mergedPrs, resolvedIssues, completedTasks, completedTasks > 0 ? 100.0 : 0.0, 0L
        );
        return new DeveloperAnalyticsResponse.ProductivityTrendPoint(
            label, commits, additions, deletions, mergedPrs, resolvedIssues, completedTasks, score
        );
    }

    private List<DeveloperAnalyticsResponse.PrMergeTrendPoint> buildPrMergeTrends(List<Object[]> prDates, LocalDate today) {
        List<DeveloperAnalyticsResponse.PrMergeTrendPoint> points = new ArrayList<>();
        DateTimeFormatter fmt = DateTimeFormatter.ofPattern("MMM d");
        for (int i = 7; i >= 0; i--) {
            LocalDate startDay = today.minusWeeks(i).minusDays(6);
            LocalDate endDay = startDay.plusDays(7);
            Instant start = startDay.atStartOfDay(ZoneOffset.UTC).toInstant();
            Instant end = endDay.atStartOfDay(ZoneOffset.UTC).toInstant();

            long opened = prDates.stream()
                .filter(p -> p[0] != null && !((Instant) p[0]).isBefore(start) && ((Instant) p[0]).isBefore(end))
                .count();
            long merged = prDates.stream()
                .filter(p -> p[1] != null && !((Instant) p[1]).isBefore(start) && ((Instant) p[1]).isBefore(end))
                .count();
            long closed = prDates.stream()
                .filter(p -> p[3] == PullRequestState.CLOSED
                    && p[2] != null && !((Instant) p[2]).isBefore(start) && ((Instant) p[2]).isBefore(end))
                .count();

            points.add(new DeveloperAnalyticsResponse.PrMergeTrendPoint(endDay.minusDays(1).format(fmt), opened, merged, closed));
        }
        return points;
    }

    private List<DeveloperAnalyticsResponse.IssueResolutionTrendPoint> buildIssueResolutionTrends(
            List<Object[]> issueProjections,
            LocalDate today
    ) {
        List<DeveloperAnalyticsResponse.IssueResolutionTrendPoint> points = new ArrayList<>();
        DateTimeFormatter fmt = DateTimeFormatter.ofPattern("MMM d");
        for (int i = 7; i >= 0; i--) {
            LocalDate startDay = today.minusWeeks(i).minusDays(6);
            LocalDate endDay = startDay.plusDays(7);
            Instant start = startDay.atStartOfDay(ZoneOffset.UTC).toInstant();
            Instant end = endDay.atStartOfDay(ZoneOffset.UTC).toInstant();

            long opened = issueProjections.stream()
                .filter(iss -> iss[0] != null && !((Instant) iss[0]).isBefore(start) && ((Instant) iss[0]).isBefore(end))
                .count();
            List<Double> resolvedHours = issueProjections.stream()
                .filter(iss -> iss[1] != null && !((Instant) iss[1]).isBefore(start) && ((Instant) iss[1]).isBefore(end) && iss[0] != null)
                .map(iss -> Math.max(0.5, Duration.between((Instant) iss[0], (Instant) iss[1]).toMinutes() / 60.0))
                .toList();
            double avgHrs = resolvedHours.isEmpty() ? 0.0
                : roundTwoDecimals(resolvedHours.stream().mapToDouble(Double::doubleValue).average().orElse(0.0));

            points.add(new DeveloperAnalyticsResponse.IssueResolutionTrendPoint(
                endDay.minusDays(1).format(fmt), opened, resolvedHours.size(), avgHrs
            ));
        }
        return points;
    }

    private List<DeveloperAnalyticsResponse.ProjectComparisonPoint> buildProjectComparison(List<Project> projects) {
        Map<Long, Long> commitsByProject = new HashMap<>();
        for (Object[] row : commitRepository.countGroupedByProject()) {
            commitsByProject.put(((Number) row[0]).longValue(), ((Number) row[1]).longValue());
        }

        List<DeveloperAnalyticsResponse.ProjectComparisonPoint> list = new ArrayList<>();
        for (Project p : projects) {
            Long pid = p.getId();
            Map<IssueStatus, Long> issueCounts = toStatusMap(issueRepository.countGroupedByStatus(pid));
            Map<TaskStatus, Long> taskCounts = toTaskStatusMap(taskRepository.countGroupedByStatus(pid));

            long totalTasks = taskCounts.values().stream().mapToLong(Long::longValue).sum();
            long doneTasks = taskCounts.getOrDefault(TaskStatus.DONE, 0L);
            long openIssues = OPEN_STATUSES.stream().mapToLong(s -> issueCounts.getOrDefault(s, 0L)).sum();
            long resolvedIssues = RESOLVED_STATUSES.stream().mapToLong(s -> issueCounts.getOrDefault(s, 0L)).sum();
            long totalIssues = openIssues + resolvedIssues;

            int completion = totalTasks == 0
                ? (totalIssues == 0 ? 0 : (int) Math.round((double) resolvedIssues * 100.0 / totalIssues))
                : (int) Math.round((double) doneTasks * 100.0 / totalTasks);

            int health = projectHealthService.evaluateProjectHealth(pid).score();
            list.add(new DeveloperAnalyticsResponse.ProjectComparisonPoint(
                pid, p.getProjectKey(), p.getName(), completion, health,
                commitsByProject.getOrDefault(pid, 0L), openIssues, resolvedIssues
            ));
        }
        return list;
    }

    private List<DeveloperAnalyticsResponse.RepositoryActivityPoint> buildRepositoryActivity(
            List<Long> queryProjectArgs,
            List<Repository> repositories
    ) {
        Map<Long, Long> commitsByRepo = new HashMap<>();
        Map<Long, long[]> prsByRepo = new HashMap<>();
        Map<Long, Long> issuesByRepo = new HashMap<>();

        for (Long pidArg : queryProjectArgs) {
            for (Object[] row : commitRepository.countGroupedByRepository(pidArg)) {
                commitsByRepo.merge(((Number) row[0]).longValue(), ((Number) row[1]).longValue(), Long::sum);
            }
            for (Object[] row : pullRequestRepository.countGroupedByRepositoryAndState(pidArg)) {
                Long rid = ((Number) row[0]).longValue();
                PullRequestState state = (PullRequestState) row[1];
                long count = ((Number) row[2]).longValue();
                long[] arr = prsByRepo.computeIfAbsent(rid, k -> new long[2]);
                arr[0] += count;
                if (state == PullRequestState.MERGED) {
                    arr[1] += count;
                }
            }
            for (Object[] row : issueRepository.countGroupedByRepository(pidArg)) {
                issuesByRepo.merge(((Number) row[0]).longValue(), ((Number) row[1]).longValue(), Long::sum);
            }
        }

        List<DeveloperAnalyticsResponse.RepositoryActivityPoint> list = new ArrayList<>();
        for (Repository r : repositories) {
            Long rid = r.getId();
            long[] prCounts = prsByRepo.getOrDefault(rid, new long[]{0, 0});
            list.add(new DeveloperAnalyticsResponse.RepositoryActivityPoint(
                rid, r.getFullName(), r.getProject().getProjectKey(), r.getPrimaryLanguage(),
                r.getSyncStatus().name(), commitsByRepo.getOrDefault(rid, 0L),
                prCounts[0], prCounts[1], issuesByRepo.getOrDefault(rid, 0L),
                r.getStarsCount(), r.getLastSyncedAt()
            ));
        }
        list.sort((a, b) -> Long.compare(b.commitsCount() + b.pullRequestsCount(), a.commitsCount() + a.pullRequestsCount()));
        return list;
    }

    private Map<IssueStatus, Long> toStatusMap(List<Object[]> rows) {
        Map<IssueStatus, Long> map = new EnumMap<>(IssueStatus.class);
        for (Object[] row : rows) {
            map.put((IssueStatus) row[0], ((Number) row[1]).longValue());
        }
        return map;
    }

    private Map<TaskStatus, Long> toTaskStatusMap(List<Object[]> rows) {
        Map<TaskStatus, Long> map = new EnumMap<>(TaskStatus.class);
        for (Object[] row : rows) {
            map.put((TaskStatus) row[0], ((Number) row[1]).longValue());
        }
        return map;
    }

    private DeveloperAnalyticsResponse emptyAnalyticsResponse(int safeDays, LocalDate today) {
        return new DeveloperAnalyticsResponse(
            safeDays,
            0.0,
            List.of(),
            buildCommitTrend(List.of(), List.of(), List.of(), today, Math.min(safeDays, 14)),
            buildWeeklyCommits(List.of(), today),
            buildMonthlyCommits(List.of(), List.of(), today),
            buildPrMergeTrends(List.of(), today),
            buildIssueResolutionTrends(List.of(), today),
            List.of(),
            List.of(),
            List.of(),
            PrTelemetryCalculator.computeCycleTimeAnalytics(List.of(), today, Instant.now()),
            PrTelemetryCalculator.computeReviewStatistics(List.of()),
            buildWeeklyProductivityTrends(List.of(), List.of(), List.of(), List.of(), today),
            buildMonthlyProductivityTrends(List.of(), List.of(), List.of(), List.of(), today)
        );
    }

    private <T> List<T> safeList(List<T> list) {
        return list != null ? list : List.of();
    }

    private double roundTwoDecimals(double val) {
        return Math.round(val * 100.0) / 100.0;
    }
}
