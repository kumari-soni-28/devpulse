package com.devpulse.seed;

import com.devpulse.dto.request.LoginRequest;
import com.devpulse.entity.AiCodeReview;
import com.devpulse.entity.Project;
import com.devpulse.entity.Sprint;
import com.devpulse.entity.Task;
import com.devpulse.repository.*;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.util.List;

import static org.hamcrest.Matchers.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
    "spring.datasource.url=jdbc:h2:mem:devpulse_seed_test;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DEFAULT_NULL_ORDERING=HIGH",
    "devpulse.demo-seed.enabled=true",
    "devpulse.demo-seed.default-password=TestDemoPass!2026"
})
@AutoConfigureMockMvc
@ActiveProfiles({"dev", "test"})
class DevDemoDataSeederTest {

    @Autowired private DevDemoDataSeeder seeder;
    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;

    @Autowired private UserRepository userRepository;
    @Autowired private ProjectRepository projectRepository;
    @Autowired private ProjectMemberRepository projectMemberRepository;
    @Autowired private RepositoryEntityRepository repositoryEntityRepository;
    @Autowired private CommitRepository commitRepository;
    @Autowired private PullRequestRepository pullRequestRepository;
    @Autowired private IssueRepository issueRepository;
    @Autowired private IssueHistoryRepository issueHistoryRepository;
    @Autowired private SprintRepository sprintRepository;
    @Autowired private TaskRepository taskRepository;
    @Autowired private TaskHistoryRepository taskHistoryRepository;
    @Autowired private QualityGateConfigurationRepository qualityGateRepository;
    @Autowired private AnalysisIntegrationRepository integrationRepository;
    @Autowired private CodeQualitySnapshotRepository snapshotRepository;
    @Autowired private CodeIssueRepository codeIssueRepository;
    @Autowired private TechnicalDebtRecordRepository debtRepository;
    @Autowired private ProjectHealthSnapshotRepository healthSnapshotRepository;
    @Autowired private ReportRepository reportRepository;
    @Autowired private NotificationRepository notificationRepository;
    @Autowired private AiCodeReviewRepository aiCodeReviewRepository;
    @Autowired private SecurityEventRepository securityEventRepository;
    @Autowired private SecurityAlertRepository securityAlertRepository;
    @Autowired private ActivityLogRepository activityLogRepository;

    private String login(String username) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new LoginRequest(username, "TestDemoPass!2026"))))
            .andExpect(status().isOk())
            .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString()).get("accessToken").asText();
    }

    @Test
    void seedDemoData_IsIdempotentAcrossAllModulesAndEnforcesRbac() throws Exception {
        // First run executed automatically via ApplicationRunner on startup; capture all counts
        long usersBefore = userRepository.count();
        long projectsBefore = projectRepository.count();
        long membersBefore = projectMemberRepository.count();
        long reposBefore = repositoryEntityRepository.count();
        long commitsBefore = commitRepository.count();
        long prsBefore = pullRequestRepository.count();
        long issuesBefore = issueRepository.count();
        long issueHistBefore = issueHistoryRepository.count();
        long sprintsBefore = sprintRepository.count();
        long tasksBefore = taskRepository.count();
        long taskHistBefore = taskHistoryRepository.count();
        long gatesBefore = qualityGateRepository.count();
        long integrationsBefore = integrationRepository.count();
        long snapshotsBefore = snapshotRepository.count();
        long codeIssuesBefore = codeIssueRepository.count();
        long debtBefore = debtRepository.count();
        long healthBefore = healthSnapshotRepository.count();
        long reportsBefore = reportRepository.count();
        long notificationsBefore = notificationRepository.count();
        long aiReviewsBefore = aiCodeReviewRepository.count();
        long secEventsBefore = securityEventRepository.count();
        long secAlertsBefore = securityAlertRepository.count();
        long activityBefore = activityLogRepository.count();

        // Execute second run explicitly to prove idempotency
        seeder.seedDemoData();

        assertEquals(10L, usersBefore);
        assertEquals(4L, projectsBefore);
        assertEquals(7L, reposBefore);
        assertEquals(6L, sprintsBefore);
        assertEquals(3L, aiReviewsBefore);
        assertTrue(tasksBefore >= 30L, "Expected at least 30 demo tasks, got " + tasksBefore);
        assertTrue(issuesBefore >= 12L, "Expected realistic issues count, got " + issuesBefore);
        assertTrue(commitsBefore >= 20L, "Expected commits count >= 20, got " + commitsBefore);
        assertEquals(8L, prsBefore);
        assertEquals(12L, codeIssuesBefore);
        assertEquals(8L, debtBefore);
        assertEquals(12L, notificationsBefore);
        assertEquals(12L, secEventsBefore);
        assertEquals(2L, secAlertsBefore);
        assertEquals(6L, reportsBefore);
        assertEquals(7L, activityBefore);

        // Zero duplicates created on second seed pass
        assertEquals(usersBefore, userRepository.count());
        assertEquals(projectsBefore, projectRepository.count());
        assertEquals(membersBefore, projectMemberRepository.count());
        assertEquals(reposBefore, repositoryEntityRepository.count());
        assertEquals(commitsBefore, commitRepository.count());
        assertEquals(prsBefore, pullRequestRepository.count());
        assertEquals(issuesBefore, issueRepository.count());
        assertEquals(issueHistBefore, issueHistoryRepository.count());
        assertEquals(sprintsBefore, sprintRepository.count());
        assertEquals(tasksBefore, taskRepository.count());
        assertEquals(taskHistBefore, taskHistoryRepository.count());
        assertEquals(gatesBefore, qualityGateRepository.count());
        assertEquals(integrationsBefore, integrationRepository.count());
        assertEquals(snapshotsBefore, snapshotRepository.count());
        assertEquals(codeIssuesBefore, codeIssueRepository.count());
        assertEquals(debtBefore, debtRepository.count());
        assertEquals(healthBefore, healthSnapshotRepository.count());
        assertEquals(reportsBefore, reportRepository.count());
        assertEquals(notificationsBefore, notificationRepository.count());
        assertEquals(aiReviewsBefore, aiCodeReviewRepository.count());
        assertEquals(secEventsBefore, securityEventRepository.count());
        assertEquals(secAlertsBefore, securityAlertRepository.count());
        assertEquals(activityBefore, activityLogRepository.count());

        // Relationship integrity & simulated AI disclosure (avoid lazy-loading outside TX)
        Project finx = projectRepository.findByProjectKeyIgnoreCase("FINX").orElseThrow();
        Project cld = projectRepository.findByProjectKeyIgnoreCase("CLD").orElseThrow();
        List<Sprint> finxSprints = sprintRepository.findByProjectIdOrderByStartDateDescIdDesc(finx.getId());
        assertEquals(3, finxSprints.size());

        List<Task> allTasks = taskRepository.findAll();
        assertTrue(allTasks.stream().anyMatch(t -> t.getAssignee() == null), "Unassigned tasks should exist for workload dashboard");

        List<AiCodeReview> reviews = aiCodeReviewRepository.findAll();
        assertTrue(reviews.stream().allMatch(r -> "DEMO_SIMULATED".equals(r.getProvider()) && r.getFindingsCount() > 0));

        // Verify authenticated role-scoped endpoints
        String adminToken = login("demo.admin");
        String pmSarahToken = login("demo.pm.sarah");
        String devAlexToken = login("demo.dev.alex");

        // Admin sees all 4 projects, security monitoring, and global quality dashboard
        mockMvc.perform(get("/api/v1/projects")
                .header("Authorization", "Bearer " + adminToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.totalElements").value(4));

        mockMvc.perform(get("/api/v1/security/events")
                .header("Authorization", "Bearer " + adminToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.totalElements", greaterThanOrEqualTo(10)));

        mockMvc.perform(get("/api/v1/quality/dashboard?period=WEEKLY")
                .header("Authorization", "Bearer " + adminToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.hasAnalysisData").value(true))
            .andExpect(jsonPath("$.totalCodeIssues", greaterThan(0)));

        // PM Sarah accesses FINX workload & notifications, but cannot access PM Raj's CLD project
        mockMvc.perform(get("/api/v1/projects/" + cld.getId())
                .header("Authorization", "Bearer " + pmSarahToken))
            .andExpect(status().isForbidden());

        MvcResult workloadRes = mockMvc.perform(get("/api/v1/workload/summary?projectId=" + finx.getId() + "&overloadThreshold=3")
                .header("Authorization", "Bearer " + pmSarahToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.unassignedTasksCount", greaterThan(0)))
            .andExpect(jsonPath("$.overloadedCount", greaterThan(0)))
            .andReturn();
        JsonNode workloadJson = objectMapper.readTree(workloadRes.getResponse().getContentAsString());
        assertTrue(workloadJson.get("developers").size() >= 4);

        mockMvc.perform(get("/api/v1/ai-reviews?projectId=" + finx.getId())
                .header("Authorization", "Bearer " + pmSarahToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.content[0].provider").value("DEMO_SIMULATED"));

        // PM Sarah and Developer Alex cannot access ADMIN security monitoring or ADMIN role management
        mockMvc.perform(get("/api/v1/security/events")
                .header("Authorization", "Bearer " + devAlexToken))
            .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/v1/security/overview")
                .header("Authorization", "Bearer " + pmSarahToken))
            .andExpect(status().isForbidden());

        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch("/api/v1/users/1/roles")
                .header("Authorization", "Bearer " + devAlexToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"roles\":[\"ADMIN\"]}"))
            .andExpect(status().isForbidden());
    }
}
