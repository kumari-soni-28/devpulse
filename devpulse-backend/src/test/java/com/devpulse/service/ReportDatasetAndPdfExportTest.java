package com.devpulse.service.report;

import com.devpulse.config.AppProperties;
import com.devpulse.dto.response.*;
import com.devpulse.entity.Project;
import com.devpulse.entity.Role;
import com.devpulse.entity.User;
import com.devpulse.entity.enums.*;
import com.devpulse.exception.BadRequestException;
import com.devpulse.exception.ForbiddenOperationException;
import com.devpulse.repository.*;
import com.devpulse.security.CustomUserDetails;
import com.devpulse.service.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ReportDatasetAndPdfExportTest {

    @Mock private ProjectService projectService;
    @Mock private UserService userService;
    @Mock private AnalyticsService analyticsService;
    @Mock private WorkloadService workloadService;
    @Mock private SprintService sprintService;
    @Mock private CodeQualityService codeQualityService;
    @Mock private ProjectHealthService projectHealthService;
    @Mock private RepositoryEntityRepository repositoryEntityRepository;
    @Mock private CommitRepository commitRepository;
    @Mock private PullRequestRepository pullRequestRepository;
    @Mock private IssueRepository issueRepository;
    @Mock private TaskRepository taskRepository;

    private PdfReportGenerator pdfGenerator;
    private ReportDatasetService datasetService;
    private Project project;
    private User pmUser;

    @BeforeEach
    void setUp() {
        pdfGenerator = new PdfReportGenerator();
        AppProperties props = new AppProperties();
        props.getReports().setMaxRowsPerExport(500);

        datasetService = new ReportDatasetService(
            projectService,
            userService,
            analyticsService,
            workloadService,
            sprintService,
            codeQualityService,
            projectHealthService,
            repositoryEntityRepository,
            commitRepository,
            pullRequestRepository,
            issueRepository,
            taskRepository,
            pdfGenerator,
            props
        );

        project = new Project();
        project.setId(10L);
        project.setProjectKey("DP");
        project.setName("DevPulse Platform");

        pmUser = new User();
        pmUser.setId(2L);
        pmUser.setUsername("pm.lead");
        pmUser.setEmail("pm@devpulse.io");
        pmUser.setFullName("PM Lead");
        pmUser.setPasswordHash("x");
        pmUser.setActive(true);
        pmUser.setRoles(Set.of(new Role(RoleName.PROJECT_MANAGER, "PM")));

        CustomUserDetails details = new CustomUserDetails(pmUser);
        SecurityContextHolder.getContext().setAuthentication(
            new UsernamePasswordAuthenticationToken(details, null, details.getAuthorities())
        );
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void pdfGenerator_ShouldBuildValidMultiPagePdfWithBrandHeadersAndPageNumbers() {
        List<List<String>> manyRows = new ArrayList<>();
        for (int i = 1; i <= 55; i++) {
            manyRows.add(List.of("Dev " + i, "BALANCED", String.valueOf(i), "85%"));
        }

        ReportPreviewResponse report = new ReportPreviewResponse(
            "Team Workload (Export)",
            ReportType.TEAM_WORKLOAD,
            10L,
            "DP",
            "DevPulse Platform",
            null,
            null,
            LocalDate.of(2026, 11, 1),
            LocalDate.of(2026, 11, 30),
            "pm.lead",
            Instant.now(),
            List.of(new ReportPreviewResponse.MetricCard("Developers", "55")),
            List.of(new ReportPreviewResponse.ChartBarItem("Dev 1", 10, "10 tasks")),
            List.of("Developer", "Status", "Tasks", "Completion"),
            manyRows,
            false,
            55
        );

        byte[] pdf = pdfGenerator.generatePdf(report);
        String raw = new String(pdf, StandardCharsets.ISO_8859_1);

        assertTrue(raw.startsWith("%PDF-1.4"));
        assertTrue(raw.trim().endsWith("%%EOF"));
        assertTrue(raw.contains("(DevPulse)"));
        assertTrue(raw.contains("(Page 1 of 2)"));
        assertTrue(raw.contains("(Page 2 of 2)"));
    }

    @Test
    void csvExporter_ShouldNeutralizeFormulasAndHandleEmptyDatasets() {
        ReportPreviewResponse emptyWithFormulaTitle = new ReportPreviewResponse(
            "=CMD|' /C calc'!A0",
            ReportType.CODE_QUALITY,
            10L,
            "DP",
            "+DangerousProject",
            null,
            "@Attacker",
            LocalDate.of(2026, 11, 1),
            LocalDate.of(2026, 11, 10),
            "pm.lead",
            Instant.now(),
            List.of(new ReportPreviewResponse.MetricCard("Score", "91.0")),
            List.of(),
            List.of("Repo", "FormulaTest"),
            List.of(),
            false,
            0
        );

        String csv = new String(datasetService.exportCsv(emptyWithFormulaTitle), StandardCharsets.UTF_8);
        assertTrue(csv.contains("'=CMD"));
        assertTrue(csv.contains("No matching records found for selected filters"));
    }

    @Test
    void buildPreview_ShouldSupportAllReportDomainsAndValidateFilters() {
        LocalDate start = LocalDate.now().minusDays(14);
        LocalDate end = LocalDate.now();

        assertThrows(BadRequestException.class,
            () -> datasetService.buildPreview(10L, ReportType.TEAM_WORKLOAD, end, start, null, null));

        when(projectService.findProjectOrThrow(10L)).thenReturn(project);

        when(workloadService.getWorkloadSummary(10L, null, null, null, null)).thenReturn(
            new TeamWorkloadSummaryResponse(5, 1, 1, 0, 0, 1, 4, 1, 2, 50.0,
                List.of(),
                List.of(new TeamWorkloadSummaryResponse.DeveloperWorkloadItem(
                    7L, "dev.a", "Dev A", "Backend", List.of("DEVELOPER"),
                    4, 1, 1, 2, 0, 2, 16, 10, 50.0, 100.0, WorkloadLevel.BALANCED, List.of()
                )),
                List.of()
            )
        );
        ReportPreviewResponse workloadPreview = datasetService.buildPreview(10L, ReportType.TEAM_WORKLOAD, start, end, null, null);
        assertEquals(1, workloadPreview.tableRows().size());
        assertEquals("Dev A (@dev.a)", workloadPreview.tableRows().get(0).get(0));

        when(sprintService.getSprints(10L, null)).thenReturn(
            List.of(new SprintResponse(
                1L, 10L, "DP", "DevPulse", "Sprint 1", "Delivery", SprintStatus.ACTIVE,
                start, end, Instant.now(), null, 2L, "pm.lead",
                6, 3, 3, 2, 1, 0, 0, 20, 10, 10, 50.0, Instant.now(), Instant.now()
            ))
        );
        ReportPreviewResponse sprintPreview = datasetService.buildPreview(10L, ReportType.SPRINT_PERFORMANCE, start, end, null, null);
        assertEquals(1, sprintPreview.tableRows().size());
        assertEquals("Sprint 1", sprintPreview.tableRows().get(0).get(0));

        when(codeQualityService.getQualityDashboard(10L, null, null, null, start, end, "WEEKLY")).thenReturn(
            new CodeQualityDashboardResponse(
                true, 88.5, 4, 1, 0, 3, 2.0, 12, "A", "A", "A", 45, false, 82.0,
                QualityGateStatus.PASSED, Instant.now(), "SonarQube", Map.of(), List.of("Java"),
                List.of(), List.of(), List.of(), List.of(), List.of()
            )
        );
        ReportPreviewResponse qualityPreview = datasetService.buildPreview(10L, ReportType.CODE_QUALITY, start, end, null, null);
        assertEquals("88.5", qualityPreview.summaryMetrics().get(0).value());

        when(projectHealthService.evaluateProjectHealthAuthorized(10L)).thenReturn(
            new ProjectHealthResponse(10L, "DP", "DevPulse Platform", 90, "HEALTHY", false, "Strong",
                List.of(),
                List.of(new ProjectHealthResponse.MetricContribution("issues", "Issue Resolution", "90%", 90.0, 20, 18.0, true, "OK")),
                List.of(), Instant.now())
        );
        ReportPreviewResponse healthPreview = datasetService.buildPreview(10L, ReportType.PROJECT_HEALTH, start, end, null, null);
        assertEquals("90 / 100", healthPreview.summaryMetrics().get(0).value());

        // Developer role cannot export another developer's personal filtered report
        User devUser = new User();
        devUser.setId(99L);
        devUser.setUsername("dev.only");
        devUser.setPasswordHash("x");
        devUser.setActive(true);
        devUser.setRoles(Set.of(new Role(RoleName.DEVELOPER, "Developer")));
        CustomUserDetails devDetails = new CustomUserDetails(devUser);
        SecurityContextHolder.getContext().setAuthentication(
            new UsernamePasswordAuthenticationToken(devDetails, null, devDetails.getAuthorities())
        );
        assertThrows(ForbiddenOperationException.class,
            () -> datasetService.buildPreview(10L, ReportType.DEVELOPER_PRODUCTIVITY, start, end, 7L, null));
    }
}
