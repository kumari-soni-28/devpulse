package com.devpulse;

import com.devpulse.entity.*;
import com.devpulse.entity.enums.*;
import com.devpulse.repository.*;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Set;
import java.util.UUID;

import static org.hamcrest.Matchers.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class Phase2AiReportsSecurityIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private UserRepository userRepository;
    @Autowired private RoleRepository roleRepository;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private ProjectRepository projectRepository;
    @Autowired private ProjectMemberRepository projectMemberRepository;
    @Autowired private RepositoryEntityRepository repositoryEntityRepository;
    @Autowired private PullRequestRepository pullRequestRepository;
    @Autowired private TaskRepository taskRepository;
    @Autowired private SecurityEventRepository securityEventRepository;
    @Autowired private SecurityAlertRepository securityAlertRepository;

    private User createUser(String prefix, RoleName roleName) {
        String suffix = UUID.randomUUID().toString().substring(0, 6);
        Role role = roleRepository.findByName(roleName).orElseThrow();
        User u = new User();
        u.setUsername(prefix + "." + suffix);
        u.setEmail(prefix + "." + suffix + "@devpulse.io");
        u.setPasswordHash(passwordEncoder.encode("StrongPass!123"));
        u.setFullName(prefix + " " + suffix);
        u.setActive(true);
        u.setRoles(Set.of(role));
        return userRepository.save(u);
    }

    private String login(String identifier, String ip) throws Exception {
        String payload = String.format("{\"identifier\":\"%s\",\"password\":\"StrongPass!123\"}", identifier);
        MvcResult result = mockMvc.perform(post("/api/v1/auth/login")
                .header("X-Forwarded-For", ip)
                .contentType(MediaType.APPLICATION_JSON)
                .content(payload))
            .andExpect(status().isOk())
            .andReturn();
        JsonNode node = objectMapper.readTree(result.getResponse().getContentAsString());
        return node.get("accessToken").asText();
    }

    @Test
    void phase2EndToEnd_AiReviewUnavailable_PdfCsvExports_AndAdminSecurityMonitoring() throws Exception {
        User admin = createUser("p2adm", RoleName.ADMIN);
        User pm = createUser("p2pm", RoleName.PROJECT_MANAGER);
        User outsiderDev = createUser("p2out", RoleName.DEVELOPER);

        String adminJwt = login(admin.getUsername(), "10.10.0.1");
        String pmJwt = login(pm.getUsername(), "10.10.0.2");
        String outsiderJwt = login(outsiderDev.getUsername(), "10.10.0.3");

        // Setup project + repo + PR + task owned by PM (outsiderDev is NOT a member)
        Project project = new Project();
        project.setProjectKey("P2" + UUID.randomUUID().toString().substring(0, 4).toUpperCase());
        project.setName("Phase 2 Verification Project");
        project.setOwner(pm);
        project.setStatus(ProjectStatus.ACTIVE);
        project = projectRepository.save(project);

        ProjectMember pmMember = new ProjectMember();
        pmMember.setProject(project);
        pmMember.setUser(pm);
        pmMember.setProjectRole(ProjectRole.PROJECT_MANAGER);
        projectMemberRepository.save(pmMember);

        Repository repo = new Repository();
        repo.setProject(project);
        repo.setName("core-service");
        repo.setFullName("devpulse/core-service-" + UUID.randomUUID().toString().substring(0, 4));
        repo.setRepoUrl("https://github.com/devpulse/core-service");
        repo.setDefaultBranch("main");
        repo.setSyncStatus(SyncStatus.SYNCED);
        repo = repositoryEntityRepository.save(repo);

        PullRequest pr = new PullRequest();
        pr.setRepository(repo);
        pr.setAuthor(pm);
        pr.setPrNumber(42);
        pr.setTitle("=InjectedFormula PR Title");
        pr.setSourceBranch("feat/security");
        pr.setTargetBranch("main");
        pr.setState(PullRequestState.OPEN);
        pr.setAdditions(40);
        pr.setDeletions(10);
        pr = pullRequestRepository.save(pr);

        Task task = new Task();
        task.setProject(project);
        task.setCreatedBy(pm);
        task.setTitle("=CMD Task Export Test");
        task.setStatus(TaskStatus.IN_PROGRESS);
        task.setPriority(Priority.HIGH);
        task.setAssignee(pm);
        task.setEstimatedHours(8);
        task.setDueDate(LocalDate.now().plusDays(3));
        taskRepository.save(task);

        // 1. AI Code Review config should cleanly report unconfigured without exposing secrets
        mockMvc.perform(get("/api/v1/ai-reviews/config")
                .header("Authorization", "Bearer " + pmJwt))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.configured").value(false))
            .andExpect(jsonPath("$.statusMessage", containsString("AI_API_KEY")));

        // Triggering AI review as member when unconfigured returns 503 Unavailable (no fake findings)
        mockMvc.perform(post("/api/v1/ai-reviews/pull-requests/" + pr.getId())
                .header("Authorization", "Bearer " + pmJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"focusAreas\":[\"Security\"]}"))
            .andExpect(status().isServiceUnavailable());

        // Outsider non-member receives 403 Forbidden
        mockMvc.perform(post("/api/v1/ai-reviews/pull-requests/" + pr.getId())
                .header("Authorization", "Bearer " + outsiderJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{}"))
            .andExpect(status().isForbidden());

        // 2. Reports Preview, PDF & CSV exports (authorized vs forbidden)
        mockMvc.perform(get("/api/v1/reports/preview")
                .param("projectId", String.valueOf(project.getId()))
                .param("reportType", "TEAM_WORKLOAD")
                .header("Authorization", "Bearer " + pmJwt))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.projectKey").value(project.getProjectKey()))
            .andExpect(jsonPath("$.summaryMetrics", not(empty())));

        MvcResult pdfRes = mockMvc.perform(get("/api/v1/reports/export-custom")
                .param("projectId", String.valueOf(project.getId()))
                .param("reportType", "TEAM_WORKLOAD")
                .param("format", "pdf")
                .header("Authorization", "Bearer " + pmJwt))
            .andExpect(status().isOk())
            .andExpect(header().string("Content-Type", containsString("application/pdf")))
            .andReturn();
        String pdfText = new String(pdfRes.getResponse().getContentAsByteArray(), StandardCharsets.ISO_8859_1);
        assertTrue(pdfText.startsWith("%PDF-1.4"));
        assertTrue(pdfText.trim().endsWith("%%EOF"));

        MvcResult csvRes = mockMvc.perform(get("/api/v1/reports/export-custom")
                .param("projectId", String.valueOf(project.getId()))
                .param("reportType", "PROJECT_HEALTH")
                .param("format", "csv")
                .header("Authorization", "Bearer " + pmJwt))
            .andExpect(status().isOk())
            .andExpect(header().string("Content-Type", containsString("text/csv")))
            .andReturn();
        assertTrue(csvRes.getResponse().getContentAsString().contains("Health Score"));

        // Non-member cannot export another project's report
        mockMvc.perform(get("/api/v1/reports/export-custom")
                .param("projectId", String.valueOf(project.getId()))
                .param("reportType", "TEAM_WORKLOAD")
                .param("format", "pdf")
                .header("Authorization", "Bearer " + outsiderJwt))
            .andExpect(status().isForbidden());

        // 3. Repeated failed logins trigger burst detection alert & non-ADMIN blocked from /api/v1/security/**
        String bruteIp = "198.51.100." + (10 + Math.abs(UUID.randomUUID().hashCode() % 200));
        for (int i = 0; i < 3; i++) {
            mockMvc.perform(post("/api/v1/auth/login")
                    .header("X-Forwarded-For", bruteIp)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"identifier\":\"" + admin.getUsername() + "\",\"password\":\"WrongPassword!1\"}"))
                .andExpect(status().isUnauthorized());
        }

        // Logout event recorded cleanly
        mockMvc.perform(post("/api/v1/auth/logout")
                .header("Authorization", "Bearer " + outsiderJwt))
            .andExpect(status().isOk());

        // Non-ADMIN blocked from Security Monitoring API
        mockMvc.perform(get("/api/v1/security/overview")
                .header("Authorization", "Bearer " + pmJwt))
            .andExpect(status().isForbidden());

        // ADMIN accesses overview, sees burst alert and events, acknowledges alert
        MvcResult secRes = mockMvc.perform(get("/api/v1/security/overview")
                .header("Authorization", "Bearer " + adminJwt))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.openAlertsCount", greaterThanOrEqualTo(1)))
            .andExpect(jsonPath("$.failedLoginsLast24h", greaterThanOrEqualTo(3)))
            .andExpect(jsonPath("$.trendSeries", not(empty())))
            .andReturn();

        JsonNode overviewJson = objectMapper.readTree(secRes.getResponse().getContentAsString());
        long alertId = overviewJson.get("openAlerts").get(0).get("id").asLong();

        mockMvc.perform(patch("/api/v1/security/alerts/" + alertId + "/status")
                .header("Authorization", "Bearer " + adminJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"status\":\"ACKNOWLEDGED\"}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("ACKNOWLEDGED"));

        mockMvc.perform(get("/api/v1/security/events")
                .param("eventType", "LOGOUT")
                .header("Authorization", "Bearer " + adminJwt))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.content", not(empty())));

        // Verify no secrets leaked in persisted security events
        for (SecurityEvent ev : securityEventRepository.findAll()) {
            String combined = (ev.getSummary() + " " + (ev.getMetadataJson() != null ? ev.getMetadataJson() : "")).toLowerCase();
            assertFalse(combined.contains("strongpass!123"));
            assertFalse(combined.contains("wrongpassword!1"));
        }
        assertTrue(securityAlertRepository.count() >= 1);
    }
}
