package com.devpulse.service;

import com.devpulse.dto.response.DashboardSummaryResponse;
import com.devpulse.dto.response.ProjectHealthResponse;
import com.devpulse.entity.Project;
import com.devpulse.entity.User;
import com.devpulse.entity.enums.IssueStatus;
import com.devpulse.entity.enums.ProjectStatus;
import com.devpulse.entity.enums.PullRequestState;
import com.devpulse.entity.enums.TaskStatus;
import com.devpulse.mapper.ActivityAndReportMapper;
import com.devpulse.repository.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;

import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DashboardServiceTest {

    @Mock
    private ProjectRepository projectRepository;
    @Mock
    private RepositoryEntityRepository repositoryEntityRepository;
    @Mock
    private CommitRepository commitRepository;
    @Mock
    private PullRequestRepository pullRequestRepository;
    @Mock
    private IssueRepository issueRepository;
    @Mock
    private TaskRepository taskRepository;
    @Mock
    private UserRepository userRepository;
    @Mock
    private ActivityLogRepository activityLogRepository;
    @Mock
    private ProjectHealthService projectHealthService;

    private DashboardService dashboardService;

    @BeforeEach
    void setUp() {
        dashboardService = new DashboardService(
            projectRepository,
            repositoryEntityRepository,
            commitRepository,
            pullRequestRepository,
            issueRepository,
            taskRepository,
            userRepository,
            activityLogRepository,
            new ActivityAndReportMapper(),
            projectHealthService
        );
    }

    @Test
    @SuppressWarnings("unchecked")
    void getSummary_ShouldAggregateWeeklyAdditionsAndDeletionsAndUseRepoCount() {
        Project project = new Project();
        project.setId(10L);
        project.setProjectKey("DP");
        project.setName("DevPulse");
        project.setStatus(ProjectStatus.ACTIVE);

        User dev = new User();
        dev.setId(1L);
        dev.setUsername("dev.one");
        dev.setFullName("Dev One");

        Instant now = Instant.now();
        when(projectRepository.findAll()).thenReturn(List.of(project));
        when(repositoryEntityRepository.countByOptionalProjectId(isNull())).thenReturn(4L);
        when(commitRepository.countByOptionalProjectId(isNull())).thenReturn(2L);
        when(pullRequestRepository.countGroupedByState(isNull()))
            .thenReturn(Collections.singletonList(new Object[]{PullRequestState.MERGED, 3L}));
        when(issueRepository.countGroupedByStatus(isNull()))
            .thenReturn(Collections.singletonList(new Object[]{IssueStatus.RESOLVED, 5L}));
        when(taskRepository.countGroupedByStatus(isNull()))
            .thenReturn(Collections.singletonList(new Object[]{TaskStatus.DONE, 6L}));
        when(taskRepository.countOverdue(isNull(), any())).thenReturn(0L);

        when(commitRepository.findCommitStatsSince(isNull(), any(Instant.class)))
            .thenReturn(List.of(
                new Object[]{now.minus(1, ChronoUnit.HOURS), 140, 35},
                new Object[]{now.minus(2, ChronoUnit.HOURS), 60, 15}
            ));
        when(pullRequestRepository.findPrDatesSince(isNull(), any(Instant.class))).thenReturn(List.of());
        when(pullRequestRepository.findPrAnalyticsProjections(isNull()))
            .thenReturn(Collections.singletonList(
                new Object[]{now.minus(10, ChronoUnit.HOURS), now.minus(4, ChronoUnit.HOURS), null, PullRequestState.MERGED, 120, 30, 4, 1L}
            ));
        when(issueRepository.findIssueAnalyticsProjections(isNull())).thenReturn(List.of());
        when(commitRepository.aggregateDeveloperCommitsSince(isNull(), any(Instant.class)))
            .thenReturn(Collections.singletonList(new Object[]{1L, 2L, 200L, 50L}));
        when(pullRequestRepository.aggregateDeveloperPrsSince(isNull(), any(Instant.class)))
            .thenReturn(Collections.singletonList(new Object[]{1L, PullRequestState.MERGED, 1L}));
        when(taskRepository.findCompletedTaskProjectionsSince(isNull(), any(Instant.class)))
            .thenReturn(Collections.singletonList(new Object[]{1L, LocalDate.now().plusDays(1), now.minus(1, ChronoUnit.HOURS)}));
        when(userRepository.findAll()).thenReturn(List.of(dev));

        when(taskRepository.countGroupedByStatus(10L))
            .thenReturn(Collections.singletonList(new Object[]{TaskStatus.DONE, 6L}));
        when(issueRepository.countGroupedByStatus(10L))
            .thenReturn(Collections.singletonList(new Object[]{IssueStatus.RESOLVED, 5L}));
        when(projectHealthService.evaluateProjectHealth(10L))
            .thenReturn(new ProjectHealthResponse(10L, "DP", "DevPulse", 92, "HEALTHY", false, "Healthy", List.of(), List.of(), List.of(), now));
        when(activityLogRepository.findAll(any(Specification.class), any(Pageable.class)))
            .thenReturn(new PageImpl<>(List.of()));

        DashboardSummaryResponse summary = dashboardService.getSummary(null);

        assertEquals(4L, summary.totalRepositories());
        assertEquals(92, summary.projectHealthScore());
        assertEquals(6.0, summary.avgPrCycleTimeHours());
        assertEquals(4.0, summary.avgPrReviewComments());
        assertEquals(100.0, summary.reviewedPrRatePercent());
        assertEquals(1, summary.developerComparison().size());
        int expectedScore = ProductivityScoreCalculator.compute(2L, 200L, 50L, 1L, 0L, 1L, 100.0, 4L);
        assertEquals(expectedScore, summary.developerComparison().get(0).productivityScore());
        DashboardSummaryResponse.WeeklyCommitPoint currentWeek = summary.weeklyCommits().get(summary.weeklyCommits().size() - 1);
        assertEquals(2L, currentWeek.commits());
        assertEquals(200L, currentWeek.additions());
        assertEquals(50L, currentWeek.deletions());
    }
}
