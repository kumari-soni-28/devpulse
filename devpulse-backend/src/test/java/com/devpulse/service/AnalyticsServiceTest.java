package com.devpulse.service;

import com.devpulse.dto.response.DeveloperAnalyticsResponse;
import com.devpulse.dto.response.ProjectHealthResponse;
import com.devpulse.entity.*;
import com.devpulse.entity.enums.*;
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
class AnalyticsServiceTest {

    @Mock
    private UserRepository userRepository;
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
    private ActivityLogRepository activityLogRepository;
    @Mock
    private ProjectHealthService projectHealthService;

    private AnalyticsService analyticsService;

    @BeforeEach
    void setUp() {
        analyticsService = new AnalyticsService(
            userRepository,
            projectRepository,
            repositoryEntityRepository,
            commitRepository,
            pullRequestRepository,
            issueRepository,
            taskRepository,
            activityLogRepository,
            new ActivityAndReportMapper(),
            projectHealthService
        );
    }

    @Test
    @SuppressWarnings("unchecked")
    void getDeveloperAnalytics_ShouldUseDatabaseAggregationsAndReturnTrends() {
        User dev = new User();
        dev.setId(1L);
        dev.setUsername("dev.alex");
        dev.setFullName("Alex Rivera");
        dev.setGithubUsername("alex-gh");

        Project project = new Project();
        project.setId(10L);
        project.setProjectKey("DP");
        project.setName("DevPulse");

        Repository repo = new Repository();
        repo.setId(20L);
        repo.setProject(project);
        repo.setFullName("org/devpulse");
        repo.setPrimaryLanguage("Java");
        repo.setSyncStatus(SyncStatus.SYNCED);
        repo.setStarsCount(50);

        Instant now = Instant.now();
        when(userRepository.findAll()).thenReturn(List.of(dev));
        when(projectRepository.findAll()).thenReturn(List.of(project));
        when(repositoryEntityRepository.findAll()).thenReturn(List.of(repo));

        when(commitRepository.aggregateDeveloperCommitsSince(isNull(), any(Instant.class)))
            .thenReturn(Collections.singletonList(new Object[]{1L, 3L, 120L, 20L}));
        when(pullRequestRepository.aggregateDeveloperPrsSince(isNull(), any(Instant.class)))
            .thenReturn(Collections.singletonList(new Object[]{1L, PullRequestState.MERGED, 2L}));
        when(issueRepository.countAssignedGroupedByDeveloper(isNull()))
            .thenReturn(Collections.singletonList(new Object[]{1L, 1L}));
        when(taskRepository.countAssignedGroupedByDeveloper(isNull()))
            .thenReturn(Collections.singletonList(new Object[]{1L, 1L}));
        when(taskRepository.findCompletedTaskProjectionsSince(isNull(), any(Instant.class)))
            .thenReturn(Collections.singletonList(new Object[]{1L, LocalDate.now().plusDays(1), now.minus(1, ChronoUnit.HOURS)}));
        when(issueRepository.findIssueAnalyticsProjections(isNull()))
            .thenReturn(Collections.singletonList(new Object[]{now.minus(10, ChronoUnit.HOURS), now.minus(2, ChronoUnit.HOURS), IssueStatus.RESOLVED, 1L, 1L}));

        when(commitRepository.findCommitStatsSince(isNull(), any(Instant.class)))
            .thenReturn(Collections.singletonList(new Object[]{now.minus(1, ChronoUnit.DAYS), 120, 20}));
        when(pullRequestRepository.findPrDatesSince(isNull(), any(Instant.class)))
            .thenReturn(Collections.singletonList(new Object[]{now.minus(2, ChronoUnit.DAYS), now.minus(1, ChronoUnit.DAYS), null, PullRequestState.MERGED}));
        when(pullRequestRepository.findPrAnalyticsProjections(isNull()))
            .thenReturn(List.of(
                new Object[]{now.minus(10, ChronoUnit.HOURS), now.minus(4, ChronoUnit.HOURS), null, PullRequestState.MERGED, 180, 40, 6, 1L},
                new Object[]{now.minus(20, ChronoUnit.HOURS), now.minus(8, ChronoUnit.HOURS), null, PullRequestState.MERGED, 80, 20, 2, 1L},
                new Object[]{now.minus(5, ChronoUnit.HOURS), null, null, PullRequestState.OPEN, 40, 10, 0, 1L}
            ));
        when(taskRepository.findCompletedTaskDatesSince(isNull(), any(Instant.class)))
            .thenReturn(List.of(now.minus(1, ChronoUnit.HOURS)));

        when(commitRepository.countGroupedByProject()).thenReturn(Collections.singletonList(new Object[]{10L, 3L}));
        when(issueRepository.countGroupedByStatus(10L)).thenReturn(Collections.singletonList(new Object[]{IssueStatus.RESOLVED, 1L}));
        when(taskRepository.countGroupedByStatus(10L)).thenReturn(Collections.singletonList(new Object[]{TaskStatus.DONE, 1L}));
        when(projectHealthService.evaluateProjectHealth(10L))
            .thenReturn(new ProjectHealthResponse(10L, "DP", "DevPulse", 88, "HEALTHY", false, "Healthy", List.of(), List.of(), List.of(), now));

        when(commitRepository.countGroupedByRepository(isNull())).thenReturn(Collections.singletonList(new Object[]{20L, 3L}));
        when(pullRequestRepository.countGroupedByRepositoryAndState(isNull()))
            .thenReturn(Collections.singletonList(new Object[]{20L, PullRequestState.MERGED, 2L}));
        when(issueRepository.countGroupedByRepository(isNull())).thenReturn(Collections.singletonList(new Object[]{20L, 1L}));
        when(activityLogRepository.findAll(any(Specification.class), any(Pageable.class)))
            .thenReturn(new PageImpl<>(List.of()));

        DeveloperAnalyticsResponse response = analyticsService.getDeveloperAnalytics(null, 30);

        assertEquals(30, response.windowDays());
        assertEquals(8.0, response.avgIssueResolutionHours());
        assertEquals(1, response.developers().size());
        DeveloperAnalyticsResponse.DeveloperMetric alex = response.developers().get(0);
        assertEquals(100.0, alex.prMergeRatePercent());
        assertEquals(100.0, alex.onTimeTaskRatePercent());
        assertEquals(8L, alex.prReviewComments());
        assertEquals(9.0, alex.avgPrCycleTimeHours());
        int expectedScore = ProductivityScoreCalculator.compute(3L, 120L, 20L, 2L, 1L, 1L, 100.0, 8L);
        assertEquals(expectedScore, alex.productivityScore());

        assertNotNull(response.prCycleTimeAnalytics());
        assertEquals(2L, response.prCycleTimeAnalytics().mergedPrCount());
        assertEquals(9.0, response.prCycleTimeAnalytics().avgCycleTimeHours());
        assertEquals(9.0, response.prCycleTimeAnalytics().medianCycleTimeHours());
        assertEquals(6.0, response.prCycleTimeAnalytics().minCycleTimeHours());
        assertEquals(12.0, response.prCycleTimeAnalytics().maxCycleTimeHours());
        assertEquals(8, response.prCycleTimeAnalytics().weeklyTrend().size());

        assertNotNull(response.prReviewStatistics());
        assertEquals(3L, response.prReviewStatistics().totalPrs());
        assertEquals(2L, response.prReviewStatistics().reviewedPrsCount());
        assertEquals(66.67, response.prReviewStatistics().reviewedPrRatePercent());
        assertEquals(8L, response.prReviewStatistics().totalReviewComments());
        assertEquals(2.67, response.prReviewStatistics().avgReviewCommentsPerPr());
        assertEquals(300L, response.prReviewStatistics().totalAdditions());
        assertEquals(70L, response.prReviewStatistics().totalDeletions());

        assertEquals(8, response.weeklyCommits().size());
        assertEquals(6, response.monthlyCommits().size());
        assertEquals(8, response.weeklyProductivityTrends().size());
        assertEquals(6, response.monthlyProductivityTrends().size());
        assertEquals(8, response.prMergeTrends().size());
        assertEquals(8, response.issueResolutionTrends().size());
        assertEquals(1, response.projectComparison().size());
        assertEquals(1, response.repositoryActivityHistory().size());
        assertEquals(3L, response.repositoryActivityHistory().get(0).commitsCount());
    }
}
