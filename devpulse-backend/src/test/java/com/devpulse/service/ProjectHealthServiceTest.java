package com.devpulse.service;

import com.devpulse.dto.response.ProjectHealthResponse;
import com.devpulse.entity.*;
import com.devpulse.entity.enums.*;
import com.devpulse.repository.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ProjectHealthServiceTest {

    @Mock
    private ProjectService projectService;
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
    private ProjectHealthSnapshotRepository snapshotRepository;

    private ProjectHealthService healthService;
    private Project project;

    @BeforeEach
    void setUp() {
        healthService = new ProjectHealthService(
            projectService,
            repositoryEntityRepository,
            commitRepository,
            pullRequestRepository,
            issueRepository,
            taskRepository,
            snapshotRepository
        );
        project = new Project();
        project.setId(1L);
        project.setProjectKey("DP");
        project.setName("DevPulse Core");
    }

    @Test
    void evaluateProjectHealth_ShouldReturnInsufficientData_WhenProjectEmpty() {
        when(projectService.findProjectOrThrow(1L)).thenReturn(project);
        when(repositoryEntityRepository.findByProjectId(1L)).thenReturn(List.of());
        when(commitRepository.findByRepositoryProjectId(1L)).thenReturn(List.of());
        when(pullRequestRepository.findByRepositoryProjectId(1L)).thenReturn(List.of());
        when(issueRepository.findByProjectId(1L)).thenReturn(List.of());
        when(taskRepository.findByProjectId(1L)).thenReturn(List.of());
        when(snapshotRepository.findByProjectIdOrderByRecordedAtAsc(1L)).thenReturn(List.of());

        ProjectHealthResponse response = healthService.evaluateProjectHealth(1L);

        assertTrue(response.insufficientData());
        assertEquals(0, response.score());
        assertEquals("INSUFFICIENT_DATA", response.healthStatus());
        assertFalse(response.recommendations().isEmpty());
        assertEquals(6, response.contributions().size());
        assertTrue(response.contributions().stream().noneMatch(ProjectHealthResponse.MetricContribution::dataAvailable));
    }

    @Test
    void evaluateProjectHealth_ShouldComputeHealthyScoreWithTransparentContributions() {
        Repository repo = new Repository();
        repo.setId(10L);
        repo.setSyncStatus(SyncStatus.SYNCED);

        Commit c = new Commit();
        c.setCommittedAt(Instant.now().minus(2, ChronoUnit.DAYS));

        PullRequest pr = new PullRequest();
        pr.setState(PullRequestState.MERGED);

        Issue resolvedIssue = new Issue();
        resolvedIssue.setStatus(IssueStatus.RESOLVED);
        resolvedIssue.setCreatedAt(Instant.now().minus(3, ChronoUnit.DAYS));

        Task doneTask = new Task();
        doneTask.setStatus(TaskStatus.DONE);
        doneTask.setDueDate(LocalDate.now().plusDays(2));

        when(projectService.findProjectOrThrow(1L)).thenReturn(project);
        when(repositoryEntityRepository.findByProjectId(1L)).thenReturn(List.of(repo));
        when(commitRepository.findByRepositoryProjectId(1L)).thenReturn(List.of(c, c, c, c, c, c, c, c, c, c));
        when(pullRequestRepository.findByRepositoryProjectId(1L)).thenReturn(List.of(pr, pr, pr, pr, pr));
        when(issueRepository.findByProjectId(1L)).thenReturn(List.of(resolvedIssue));
        when(taskRepository.findByProjectId(1L)).thenReturn(List.of(doneTask));
        when(snapshotRepository.findByProjectIdOrderByRecordedAtAsc(1L)).thenReturn(List.of());

        ProjectHealthResponse response = healthService.evaluateProjectHealth(1L);

        assertFalse(response.insufficientData());
        assertEquals("HEALTHY", response.healthStatus());
        assertEquals(100, response.score());
        assertTrue(response.summaryExplanation().contains("HEALTHY"));
    }

    @Test
    void captureSnapshot_ShouldDetectStaleIssuesOverdueTasksAndPersistHistory() {
        Issue staleIssue = new Issue();
        staleIssue.setStatus(IssueStatus.OPEN);
        staleIssue.setCreatedAt(Instant.now().minus(25, ChronoUnit.DAYS));

        Task overdueTask = new Task();
        overdueTask.setStatus(TaskStatus.IN_PROGRESS);
        overdueTask.setDueDate(LocalDate.now().minusDays(4));

        when(projectService.findProjectOrThrow(1L)).thenReturn(project);
        when(repositoryEntityRepository.findByProjectId(1L)).thenReturn(List.of());
        when(commitRepository.findByRepositoryProjectId(1L)).thenReturn(List.of());
        when(pullRequestRepository.findByRepositoryProjectId(1L)).thenReturn(List.of());
        when(issueRepository.findByProjectId(1L)).thenReturn(List.of(staleIssue));
        when(taskRepository.findByProjectId(1L)).thenReturn(List.of(overdueTask));
        when(snapshotRepository.save(any(ProjectHealthSnapshot.class))).thenAnswer(inv -> inv.getArgument(0));
        when(snapshotRepository.findByProjectIdOrderByRecordedAtAsc(1L)).thenReturn(List.of());

        ProjectHealthResponse snapshot = healthService.captureSnapshot(1L);

        assertEquals("CRITICAL", snapshot.healthStatus());
        assertEquals(0, snapshot.score());
        assertTrue(snapshot.recommendations().stream().anyMatch(r -> r.contains("stale")));
        assertTrue(snapshot.recommendations().stream().anyMatch(r -> r.contains("overdue")));
        verify(snapshotRepository).save(any(ProjectHealthSnapshot.class));
    }
}
