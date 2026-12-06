package com.devpulse.service;

import com.devpulse.dto.response.ProjectHealthResponse;
import com.devpulse.entity.*;
import com.devpulse.entity.enums.IssueStatus;
import com.devpulse.entity.enums.PullRequestState;
import com.devpulse.entity.enums.SyncStatus;
import com.devpulse.entity.enums.TaskStatus;
import com.devpulse.repository.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;

@Service
public class ProjectHealthService {

    private static final EnumSet<IssueStatus> OPEN_STATUSES = EnumSet.of(
        IssueStatus.OPEN, IssueStatus.IN_PROGRESS, IssueStatus.IN_REVIEW, IssueStatus.REOPENED
    );
    private static final EnumSet<IssueStatus> RESOLVED_STATUSES = EnumSet.of(
        IssueStatus.RESOLVED, IssueStatus.CLOSED
    );

    private static final int STALE_ISSUE_DAYS = 14;

    private final ProjectService projectService;
    private final RepositoryEntityRepository repositoryEntityRepository;
    private final CommitRepository commitRepository;
    private final PullRequestRepository pullRequestRepository;
    private final IssueRepository issueRepository;
    private final TaskRepository taskRepository;
    private final ProjectHealthSnapshotRepository snapshotRepository;

    public ProjectHealthService(
            ProjectService projectService,
            RepositoryEntityRepository repositoryEntityRepository,
            CommitRepository commitRepository,
            PullRequestRepository pullRequestRepository,
            IssueRepository issueRepository,
            TaskRepository taskRepository,
            ProjectHealthSnapshotRepository snapshotRepository
    ) {
        this.projectService = projectService;
        this.repositoryEntityRepository = repositoryEntityRepository;
        this.commitRepository = commitRepository;
        this.pullRequestRepository = pullRequestRepository;
        this.issueRepository = issueRepository;
        this.taskRepository = taskRepository;
        this.snapshotRepository = snapshotRepository;
    }

    @Transactional(readOnly = true)
    public ProjectHealthResponse evaluateProjectHealthAuthorized(Long projectId) {
        Project project = projectService.findProjectOrThrow(projectId);
        projectService.verifyProjectMemberAccess(project);
        return evaluateProjectHealth(projectId);
    }

    @Transactional
    public ProjectHealthResponse captureSnapshotAuthorized(Long projectId) {
        Project project = projectService.findProjectOrThrow(projectId);
        projectService.verifyProjectManagementAccess(project);
        return captureSnapshot(projectId);
    }

    @Transactional(readOnly = true)
    public List<ProjectHealthResponse.HealthHistoryPoint> getHealthHistoryAuthorized(Long projectId) {
        Project project = projectService.findProjectOrThrow(projectId);
        projectService.verifyProjectMemberAccess(project);
        return getHealthHistory(projectId);
    }

    @Transactional(readOnly = true)
    public ProjectHealthResponse evaluateProjectHealth(Long projectId) {
        Project project = projectService.findProjectOrThrow(projectId);
        EvaluationResult result = evaluate(project);
        List<ProjectHealthResponse.HealthHistoryPoint> history = getHealthHistory(projectId);

        return new ProjectHealthResponse(
            project.getId(),
            project.getProjectKey(),
            project.getName(),
            result.score(),
            result.healthStatus(),
            result.insufficientData(),
            result.summaryExplanation(),
            result.recommendations(),
            result.contributions(),
            history,
            Instant.now()
        );
    }

    @Transactional
    public ProjectHealthResponse captureSnapshot(Long projectId) {
        Project project = projectService.findProjectOrThrow(projectId);
        EvaluationResult result = evaluate(project);

        ProjectHealthSnapshot snapshot = new ProjectHealthSnapshot();
        snapshot.setProject(project);
        snapshot.setScore(result.score());
        snapshot.setHealthStatus(result.healthStatus());
        snapshot.setIssueResolutionScore(findMetricScore(result.contributions(), "ISSUE_RESOLUTION_RATE"));
        snapshot.setPrActivityScore(findMetricScore(result.contributions(), "PR_ACTIVITY"));
        snapshot.setStaleIssueScore(findMetricScore(result.contributions(), "STALE_ISSUES"));
        snapshot.setRepoActivityScore(findMetricScore(result.contributions(), "REPOSITORY_ACTIVITY"));
        snapshot.setTaskCompletionScore(findMetricScore(result.contributions(), "TASK_COMPLETION_RATE"));
        snapshot.setOverdueTaskScore(findMetricScore(result.contributions(), "OVERDUE_TASKS"));
        snapshot.setExplanation(result.summaryExplanation());
        snapshot.setRecordedAt(Instant.now());
        snapshotRepository.save(snapshot);

        List<ProjectHealthResponse.HealthHistoryPoint> history = getHealthHistory(projectId);
        return new ProjectHealthResponse(
            project.getId(),
            project.getProjectKey(),
            project.getName(),
            result.score(),
            result.healthStatus(),
            result.insufficientData(),
            result.summaryExplanation(),
            result.recommendations(),
            result.contributions(),
            history,
            snapshot.getRecordedAt()
        );
    }

    @Transactional(readOnly = true)
    public List<ProjectHealthResponse.HealthHistoryPoint> getHealthHistory(Long projectId) {
        projectService.findProjectOrThrow(projectId);
        return snapshotRepository.findByProjectIdOrderByRecordedAtAsc(projectId).stream()
            .map(s -> new ProjectHealthResponse.HealthHistoryPoint(
                s.getId(),
                s.getScore(),
                s.getHealthStatus(),
                s.getIssueResolutionScore(),
                s.getPrActivityScore(),
                s.getStaleIssueScore(),
                s.getRepoActivityScore(),
                s.getTaskCompletionScore(),
                s.getOverdueTaskScore(),
                s.getExplanation(),
                s.getRecordedAt()
            ))
            .toList();
    }

    public EvaluationResult computeForData(
            List<Repository> repos,
            List<Commit> commits,
            List<PullRequest> prs,
            List<Issue> issues,
            List<Task> tasks
    ) {
        Instant now = Instant.now();
        Instant staleCutoff = now.minus(Duration.ofDays(STALE_ISSUE_DAYS));
        Instant thirtyDaysAgo = now.minus(Duration.ofDays(30));
        LocalDate today = LocalDate.now();

        List<ProjectHealthResponse.MetricContribution> rawMetrics = new ArrayList<>();
        List<String> recommendations = new ArrayList<>();

        // 1. Issue Resolution Rate (25%)
        long resolvedIssues = issues.stream().filter(i -> RESOLVED_STATUSES.contains(i.getStatus())).count();
        if (issues.isEmpty()) {
            rawMetrics.add(missingMetric("ISSUE_RESOLUTION_RATE", "Issue Resolution Rate", 25,
                "No issues logged yet; excluded from score weighting."));
        } else {
            double score = roundTwo((double) resolvedIssues * 100.0 / issues.size());
            rawMetrics.add(activeMetric("ISSUE_RESOLUTION_RATE", "Issue Resolution Rate",
                resolvedIssues + "/" + issues.size() + " resolved", score, 25,
                roundTwo(score) + "% of project issues are resolved or closed."));
            if (score < 60.0) {
                recommendations.add("Prioritize resolving open issues (" + (issues.size() - resolvedIssues) + " remaining) to raise resolution rate.");
            }
        }

        // 2. Pull Request Activity & Merge Rate (15%)
        if (prs.isEmpty()) {
            rawMetrics.add(missingMetric("PR_ACTIVITY", "Pull Request Activity", 15,
                "No pull requests synced yet; excluded from score weighting."));
        } else {
            long mergedPrs = prs.stream().filter(pr -> pr.getState() == PullRequestState.MERGED).count();
            double mergeRate = (double) mergedPrs * 100.0 / prs.size();
            double volumeBonus = Math.min(100.0, prs.size() * 20.0);
            double score = roundTwo(mergeRate * 0.70 + volumeBonus * 0.30);
            rawMetrics.add(activeMetric("PR_ACTIVITY", "Pull Request Activity",
                mergedPrs + "/" + prs.size() + " merged", score, 15,
                "Combines PR merge rate (" + Math.round(mergeRate) + "%) and PR review throughput."));
            if (mergeRate < 50.0) {
                recommendations.add("Review and merge open pull requests to reduce code integration bottlenecks.");
            }
        }

        // 3. Stale Issues (15%)
        List<Issue> openIssuesList = issues.stream().filter(i -> OPEN_STATUSES.contains(i.getStatus())).toList();
        if (openIssuesList.isEmpty()) {
            if (issues.isEmpty()) {
                rawMetrics.add(missingMetric("STALE_ISSUES", "Issue Freshness (Non-Stale)", 15,
                    "No open issues to evaluate staleness."));
            } else {
                rawMetrics.add(activeMetric("STALE_ISSUES", "Issue Freshness (Non-Stale)",
                    "0 stale open issues", 100.0, 15,
                    "All issues are resolved; zero stale backlog."));
            }
        } else {
            long staleCount = openIssuesList.stream()
                .filter(i -> i.getCreatedAt() != null && i.getCreatedAt().isBefore(staleCutoff))
                .count();
            double score = roundTwo(Math.max(0.0, 100.0 - ((double) staleCount * 100.0 / openIssuesList.size())));
            rawMetrics.add(activeMetric("STALE_ISSUES", "Issue Freshness (Non-Stale)",
                staleCount + "/" + openIssuesList.size() + " stale (>" + STALE_ISSUE_DAYS + "d)", score, 15,
                staleCount == 0
                    ? "No open issues have aged past " + STALE_ISSUE_DAYS + " days."
                    : staleCount + " open issue(s) have been unresolved for over " + STALE_ISSUE_DAYS + " days."));
            if (staleCount > 0) {
                recommendations.add("Triage " + staleCount + " stale issue(s) older than " + STALE_ISSUE_DAYS + " days.");
            }
        }

        // 4. Repository Activity (15%)
        if (repos.isEmpty()) {
            rawMetrics.add(missingMetric("REPOSITORY_ACTIVITY", "Repository Activity & Sync", 15,
                "No repositories connected yet; excluded from score weighting."));
        } else {
            long recentCommits = commits.stream()
                .filter(c -> c.getCommittedAt() != null && !c.getCommittedAt().isBefore(thirtyDaysAgo))
                .count();
            long healthyRepos = repos.stream().filter(r -> r.getSyncStatus() != SyncStatus.FAILED).count();
            double syncHealth = (double) healthyRepos * 100.0 / repos.size();
            double commitCadence = Math.min(100.0, (double) recentCommits / 10.0 * 100.0);
            double score = roundTwo(commitCadence * 0.65 + syncHealth * 0.35);
            rawMetrics.add(activeMetric("REPOSITORY_ACTIVITY", "Repository Activity & Sync",
                recentCommits + " commits (30d), " + healthyRepos + "/" + repos.size() + " healthy", score, 15,
                "Evaluates 30-day commit cadence (" + recentCommits + " commits) and GitHub sync reliability."));
            if (healthyRepos < repos.size()) {
                recommendations.add("Re-sync or check credentials for repositories in FAILED sync state.");
            }
            if (recentCommits == 0) {
                recommendations.add("Synchronize repositories or push commits to keep repository telemetry current.");
            }
        }

        // 5. Task Completion Rate (15%) & 6. Overdue Tasks (15%)
        if (tasks.isEmpty()) {
            rawMetrics.add(missingMetric("TASK_COMPLETION_RATE", "Task Completion Rate", 15,
                "No sprint tasks created yet; excluded from score weighting."));
            rawMetrics.add(missingMetric("OVERDUE_TASKS", "On-Time Task Delivery", 15,
                "No tasks with deadlines yet; excluded from score weighting."));
        } else {
            long completedTasks = tasks.stream().filter(t -> t.getStatus() == TaskStatus.DONE).count();
            double completionScore = roundTwo((double) completedTasks * 100.0 / tasks.size());
            rawMetrics.add(activeMetric("TASK_COMPLETION_RATE", "Task Completion Rate",
                completedTasks + "/" + tasks.size() + " done", completionScore, 15,
                roundTwo(completionScore) + "% of project tasks are completed."));

            long overdueTasks = tasks.stream()
                .filter(t -> t.getDueDate() != null && t.getDueDate().isBefore(today) && t.getStatus() != TaskStatus.DONE)
                .count();
            double onTimeScore = roundTwo(Math.max(0.0, 100.0 - ((double) overdueTasks * 100.0 / tasks.size())));
            rawMetrics.add(activeMetric("OVERDUE_TASKS", "On-Time Task Delivery",
                overdueTasks + " overdue of " + tasks.size(), onTimeScore, 15,
                overdueTasks == 0 ? "Zero overdue tasks." : overdueTasks + " task(s) are past their due date."));
            if (overdueTasks > 0) {
                recommendations.add("Reassign or reschedule " + overdueTasks + " overdue task(s) to restore delivery velocity.");
            }
        }

        int activeWeightSum = rawMetrics.stream()
            .filter(ProjectHealthResponse.MetricContribution::dataAvailable)
            .mapToInt(ProjectHealthResponse.MetricContribution::weightPercent)
            .sum();

        if (activeWeightSum == 0) {
            recommendations.add("Connect a repository, log issues, or create sprint tasks to compute a live Project Health Score.");
            return new EvaluationResult(
                0,
                "INSUFFICIENT_DATA",
                true,
                "Insufficient telemetry: this project has no repositories, issues, pull requests, or tasks yet.",
                recommendations,
                rawMetrics
            );
        }

        // Re-normalize weighted contributions so active metrics sum cleanly to 100% of the score
        List<ProjectHealthResponse.MetricContribution> normalized = new ArrayList<>();
        double totalScore = 0.0;
        for (ProjectHealthResponse.MetricContribution m : rawMetrics) {
            if (!m.dataAvailable()) {
                normalized.add(m);
            } else {
                double effectiveWeight = (double) m.weightPercent() / activeWeightSum;
                double contribution = roundTwo(m.normalizedScore() * effectiveWeight);
                totalScore += contribution;
                normalized.add(new ProjectHealthResponse.MetricContribution(
                    m.key(), m.label(), m.rawValue(), m.normalizedScore(),
                    m.weightPercent(), contribution, true, m.explanation()
                ));
            }
        }

        int finalScore = (int) Math.max(0, Math.min(100, Math.round(totalScore)));
        String status = finalScore >= 75 ? "HEALTHY" : finalScore >= 50 ? "AT_RISK" : "CRITICAL";
        String summary = buildSummaryExplanation(finalScore, status, normalized);

        return new EvaluationResult(finalScore, status, false, summary, recommendations, normalized);
    }

    private EvaluationResult evaluate(Project project) {
        Long pid = project.getId();
        return computeForData(
            repositoryEntityRepository.findByProjectId(pid),
            commitRepository.findByRepositoryProjectId(pid),
            pullRequestRepository.findByRepositoryProjectId(pid),
            issueRepository.findByProjectId(pid),
            taskRepository.findByProjectId(pid)
        );
    }

    private String buildSummaryExplanation(
            int finalScore,
            String status,
            List<ProjectHealthResponse.MetricContribution> contributions
    ) {
        List<ProjectHealthResponse.MetricContribution> active = contributions.stream()
            .filter(ProjectHealthResponse.MetricContribution::dataAvailable)
            .sorted((a, b) -> Double.compare(a.normalizedScore(), b.normalizedScore()))
            .toList();

        ProjectHealthResponse.MetricContribution weakest = active.get(0);
        ProjectHealthResponse.MetricContribution strongest = active.get(active.size() - 1);

        if ("HEALTHY".equals(status)) {
            return "Project is HEALTHY (" + finalScore + "/100). Strongest signal: " + strongest.label()
                + " (" + Math.round(strongest.normalizedScore()) + "%).";
        }
        if ("AT_RISK".equals(status)) {
            return "Project is AT RISK (" + finalScore + "/100). Strongest signal: " + strongest.label()
                + " (" + Math.round(strongest.normalizedScore()) + "%), while " + weakest.label()
                + " (" + Math.round(weakest.normalizedScore()) + "%) is pulling the score down.";
        }
        return "Project is CRITICAL (" + finalScore + "/100). Primary bottleneck: " + weakest.label()
            + " (" + Math.round(weakest.normalizedScore()) + "% — " + weakest.rawValue() + ").";
    }

    private ProjectHealthResponse.MetricContribution missingMetric(String key, String label, int weight, String explanation) {
        return new ProjectHealthResponse.MetricContribution(key, label, "No data", null, weight, 0.0, false, explanation);
    }

    private ProjectHealthResponse.MetricContribution activeMetric(
            String key, String label, String rawValue, double score, int weight, String explanation
    ) {
        return new ProjectHealthResponse.MetricContribution(key, label, rawValue, score, weight, 0.0, true, explanation);
    }

    private Double findMetricScore(List<ProjectHealthResponse.MetricContribution> list, String key) {
        return list.stream()
            .filter(m -> m.key().equals(key) && m.dataAvailable())
            .map(ProjectHealthResponse.MetricContribution::normalizedScore)
            .findFirst()
            .orElse(null);
    }

    private double roundTwo(double val) {
        return Math.round(val * 100.0) / 100.0;
    }

    public record EvaluationResult(
        int score,
        String healthStatus,
        boolean insufficientData,
        String summaryExplanation,
        List<String> recommendations,
        List<ProjectHealthResponse.MetricContribution> contributions
    ) {}
}
