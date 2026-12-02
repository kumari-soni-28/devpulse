package com.devpulse.service;

import com.devpulse.dto.request.ReportGenerateRequest;
import com.devpulse.dto.response.ReportResponse;
import com.devpulse.entity.*;
import com.devpulse.entity.enums.*;
import com.devpulse.mapper.ActivityAndReportMapper;
import com.devpulse.repository.*;
import com.devpulse.security.CustomUserDetails;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ReportServiceTest {

    @Mock
    private ReportRepository reportRepository;
    @Mock
    private CommitRepository commitRepository;
    @Mock
    private PullRequestRepository pullRequestRepository;
    @Mock
    private IssueRepository issueRepository;
    @Mock
    private TaskRepository taskRepository;
    @Mock
    private RepositoryEntityRepository repositoryEntityRepository;
    @Mock
    private ProjectService projectService;
    @Mock
    private UserService userService;
    @Mock
    private ProjectHealthService projectHealthService;
    @Mock
    private ActivityLogService activityLogService;

    private ReportService reportService;
    private User actor;
    private Project project;

    @BeforeEach
    void setUp() {
        reportService = new ReportService(
            reportRepository,
            commitRepository,
            pullRequestRepository,
            issueRepository,
            taskRepository,
            repositoryEntityRepository,
            projectService,
            userService,
            projectHealthService,
            activityLogService,
            new ActivityAndReportMapper(),
            new ObjectMapper()
        );

        actor = new User();
        actor.setId(1L);
        actor.setUsername("pm.user");
        actor.setEmail("pm@devpulse.io");
        actor.setFullName("PM User");
        actor.setPasswordHash("hashed");
        actor.setActive(true);
        actor.setRoles(Set.of(new Role(RoleName.PROJECT_MANAGER, "PM")));

        project = new Project();
        project.setId(10L);
        project.setProjectKey("DP");
        project.setName("DevPulse");

        CustomUserDetails principal = new CustomUserDetails(actor);
        SecurityContextHolder.getContext().setAuthentication(
            new UsernamePasswordAuthenticationToken(principal, null, principal.getAuthorities())
        );
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void generateReportAndExportCsv_ShouldProduceStructuredCsvWithFormulaProtection() {
        ReportGenerateRequest request = new ReportGenerateRequest(
            10L, "Weekly Health Report", ReportType.WEEKLY_PROJECT,
            LocalDate.now().minusDays(7), LocalDate.now()
        );

        when(projectService.findProjectOrThrow(10L)).thenReturn(project);
        when(userService.findUserOrThrow(1L)).thenReturn(actor);
        when(commitRepository.countByRepositoryProjectIdAndCommittedAtBetween(any(), any(), any())).thenReturn(15L);
        when(pullRequestRepository.countByRepositoryProjectIdAndCreatedAtBetween(any(), any(), any())).thenReturn(4L);
        when(pullRequestRepository.countByRepositoryProjectIdAndStateAndMergedAtBetween(any(), any(), any(), any())).thenReturn(3L);
        when(issueRepository.countByProjectIdAndStatusIn(any(), any())).thenReturn(2L);
        when(issueRepository.countByProjectIdAndStatusInAndResolvedAtBetween(any(), any(), any(), any())).thenReturn(5L);
        when(taskRepository.countByProjectIdAndStatusAndCompletedAtBetween(any(), any(), any(), any())).thenReturn(6L);
        when(taskRepository.countByProjectIdAndDueDateBeforeAndStatusNot(any(), any(), any())).thenReturn(1L);
        when(repositoryEntityRepository.findByProjectId(10L)).thenReturn(List.of());
        when(commitRepository.findByRepositoryProjectId(10L)).thenReturn(List.of());
        when(pullRequestRepository.findByRepositoryProjectId(10L)).thenReturn(List.of());
        when(issueRepository.findByProjectId(10L)).thenReturn(List.of());
        when(taskRepository.findByProjectId(10L)).thenReturn(List.of());
        when(projectHealthService.computeForData(any(), any(), any(), any(), any()))
            .thenReturn(new ProjectHealthService.EvaluationResult(85, "HEALTHY", false, "Good", List.of(), List.of()));
        when(reportRepository.save(any(Report.class))).thenAnswer(inv -> {
            Report r = inv.getArgument(0);
            r.setId(44L);
            return r;
        });

        ReportResponse generated = reportService.generateReport(request);
        assertEquals(44L, generated.id());
        assertEquals(15, generated.totalCommits());
        assertTrue(generated.summaryJson().contains("\"healthScore\":85"));

        Report persisted = new Report();
        persisted.setId(44L);
        persisted.setProject(project);
        persisted.setGeneratedBy(actor);
        persisted.setTitle("=CMD|Weekly");
        persisted.setReportType(ReportType.WEEKLY_PROJECT);
        persisted.setPeriodStart(LocalDate.now().minusDays(7));
        persisted.setPeriodEnd(LocalDate.now());
        persisted.setTotalCommits(15);
        persisted.setGeneratedAt(Instant.now());

        Issue inPeriodIssue = new Issue();
        inPeriodIssue.setIssueKey("DP-101");
        inPeriodIssue.setTitle("In period bug");
        inPeriodIssue.setStatus(IssueStatus.OPEN);
        inPeriodIssue.setPriority(Priority.HIGH);
        inPeriodIssue.setCreatedAt(Instant.now());

        Issue outOfPeriodIssue = new Issue();
        outOfPeriodIssue.setIssueKey("DP-99");
        outOfPeriodIssue.setTitle("Old archived bug");
        outOfPeriodIssue.setStatus(IssueStatus.OPEN);
        outOfPeriodIssue.setPriority(Priority.LOW);
        outOfPeriodIssue.setCreatedAt(Instant.now().minusSeconds(60L * 60 * 24 * 60));

        when(issueRepository.findByProjectId(10L)).thenReturn(List.of(inPeriodIssue, outOfPeriodIssue));
        when(reportRepository.findById(44L)).thenReturn(Optional.of(persisted));

        String csv = reportService.exportReportAsCsv(44L);
        assertTrue(csv.contains("Section,Item,Metric1"));
        assertTrue(csv.contains("'=CMD|Weekly"));
        assertTrue(csv.contains("Commits=15"));
        assertTrue(csv.contains("DP-101"));
        assertFalse(csv.contains("DP-99"));
    }
}
