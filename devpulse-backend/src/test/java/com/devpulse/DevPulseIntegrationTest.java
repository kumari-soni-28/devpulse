package com.devpulse;

import com.devpulse.dto.request.*;
import com.devpulse.entity.Role;
import com.devpulse.entity.User;
import com.devpulse.entity.enums.*;
import com.devpulse.repository.RoleRepository;
import com.devpulse.repository.UserRepository;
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

import java.time.LocalDate;
import java.util.Set;

import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class DevPulseIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private RoleRepository roleRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Test
    void contextLoadsAndFullSaasWorkflowExecutesEndToEnd() throws Exception {
        // 1. Unauthenticated request to protected endpoint returns 401
        mockMvc.perform(get("/api/v1/projects"))
            .andExpect(status().isUnauthorized());

        // 2. Register a developer account
        RegisterRequest registerRequest = new RegisterRequest(
            "dev.one", "devone@devpulse.io", "Password123!", "Dev One", "Backend Developer", "devone-gh"
        );
        MvcResult regResult = mockMvc.perform(post("/api/v1/auth/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(registerRequest)))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.accessToken").isNotEmpty())
            .andExpect(jsonPath("$.user.roles[0]").value("DEVELOPER"))
            .andReturn();

        String devToken = objectMapper.readTree(regResult.getResponse().getContentAsString())
            .get("accessToken").asText();

        // 3. Developer can read own profile, but cannot create projects (403 Forbidden)
        mockMvc.perform(get("/api/v1/users/me")
                .header("Authorization", "Bearer " + devToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.username").value("dev.one"));

        ProjectRequest projectRequest = new ProjectRequest(
            "Analytics Engine", "ANL", "Metrics pipeline", ProjectStatus.ACTIVE,
            LocalDate.now(), LocalDate.now().plusMonths(3)
        );
        mockMvc.perform(post("/api/v1/projects")
                .header("Authorization", "Bearer " + devToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(projectRequest)))
            .andExpect(status().isForbidden());

        // 4. Create a PROJECT_MANAGER account, log in, and create project successfully
        Role pmRole = roleRepository.findByName(RoleName.PROJECT_MANAGER).orElseThrow();
        User pm = new User();
        pm.setUsername("pm.one");
        pm.setEmail("pmone@devpulse.io");
        pm.setPasswordHash(passwordEncoder.encode("ManagerPass123!"));
        pm.setFullName("PM One");
        pm.setActive(true);
        pm.setRoles(Set.of(pmRole));
        userRepository.save(pm);

        MvcResult loginResult = mockMvc.perform(post("/api/v1/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new LoginRequest("pmone@devpulse.io", "ManagerPass123!"))))
            .andExpect(status().isOk())
            .andReturn();

        JsonNode loginJson = objectMapper.readTree(loginResult.getResponse().getContentAsString());
        String pmToken = loginJson.get("accessToken").asText();

        MvcResult projResult = mockMvc.perform(post("/api/v1/projects")
                .header("Authorization", "Bearer " + pmToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(projectRequest)))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.projectKey").value("ANL"))
            .andExpect(jsonPath("$.memberCount").value(1))
            .andReturn();

        long projectId = objectMapper.readTree(projResult.getResponse().getContentAsString()).get("id").asLong();

        // 5. Connect a repository, create an issue & task, verify issue history
        RepositoryRequest repoRequest = new RepositoryRequest(
            projectId, "analytics-api", "devpulse-org/analytics-api", GitProvider.GITHUB,
            "https://github.com/devpulse-org/analytics-api", "main", "Java", "Analytics service", false
        );
        MvcResult repoRes = mockMvc.perform(post("/api/v1/repositories")
                .header("Authorization", "Bearer " + pmToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(repoRequest)))
            .andExpect(status().isCreated())
            .andReturn();
        long repoId = objectMapper.readTree(repoRes.getResponse().getContentAsString()).get("id").asLong();

        IssueCreateRequest issueReq = new IssueCreateRequest(
            projectId, repoId, null, "Fix slow query", "Needs index",
            IssueType.PERFORMANCE, Priority.HIGH, Severity.MAJOR, LocalDate.now().plusDays(5)
        );
        MvcResult issueRes = mockMvc.perform(post("/api/v1/issues")
                .header("Authorization", "Bearer " + pmToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(issueReq)))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.overdue").value(false))
            .andReturn();
        long issueId = objectMapper.readTree(issueRes.getResponse().getContentAsString()).get("id").asLong();

        mockMvc.perform(patch("/api/v1/issues/" + issueId + "/status")
                .header("Authorization", "Bearer " + pmToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new IssueStatusUpdateRequest(IssueStatus.RESOLVED, "Indexed column"))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("RESOLVED"))
            .andExpect(jsonPath("$.resolutionHours").isNumber());

        mockMvc.perform(get("/api/v1/issues/" + issueId + "/history")
                .header("Authorization", "Bearer " + pmToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$[0].eventType").value("STATUS_CHANGED"));

        TaskCreateRequest taskReq = new TaskCreateRequest(
            projectId, issueId, null, "Add Flyway index migration", "Verify plan",
            Priority.HIGH, 3, LocalDate.now().plusDays(2)
        );
        mockMvc.perform(post("/api/v1/tasks")
                .header("Authorization", "Bearer " + pmToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(taskReq)))
            .andExpect(status().isCreated());

        // 6. Smart Project Health Score + Snapshot + History
        mockMvc.perform(post("/api/v1/projects/" + projectId + "/health/snapshot")
                .header("Authorization", "Bearer " + pmToken))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.score").isNumber())
            .andExpect(jsonPath("$.contributions").isArray())
            .andExpect(jsonPath("$.history[0].score").isNumber());

        // 7. Dashboard, Analytics, and Report CSV Export
        mockMvc.perform(get("/api/v1/dashboard/summary")
                .header("Authorization", "Bearer " + pmToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.totalProjects").value(1))
            .andExpect(jsonPath("$.projectHealthScore").isNumber());

        mockMvc.perform(get("/api/v1/analytics/developers")
                .header("Authorization", "Bearer " + pmToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.weeklyCommits").isArray())
            .andExpect(jsonPath("$.monthlyCommits").isArray())
            .andExpect(jsonPath("$.repositoryActivityHistory").isArray());

        ReportGenerateRequest repReq = new ReportGenerateRequest(
            projectId, "Weekly Project Pulse", ReportType.WEEKLY_PROJECT,
            LocalDate.now().minusDays(7), LocalDate.now()
        );
        MvcResult repRes = mockMvc.perform(post("/api/v1/reports/generate")
                .header("Authorization", "Bearer " + pmToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(repReq)))
            .andExpect(status().isCreated())
            .andReturn();
        long reportId = objectMapper.readTree(repRes.getResponse().getContentAsString()).get("id").asLong();

        mockMvc.perform(get("/api/v1/reports/" + reportId + "/export?format=csv")
                .header("Authorization", "Bearer " + pmToken))
            .andExpect(status().isOk())
            .andExpect(header().string("Content-Disposition", containsString("devpulse-report-" + reportId + ".csv")))
            .andExpect(content().string(containsString("REPORT_SUMMARY")));

        // 8. Non-member DEVELOPER is blocked from reading/mutating foreign project issues, tasks, and repo sync (403)
        mockMvc.perform(get("/api/v1/issues/" + issueId)
                .header("Authorization", "Bearer " + devToken))
            .andExpect(status().isForbidden());

        mockMvc.perform(patch("/api/v1/issues/" + issueId + "/status")
                .header("Authorization", "Bearer " + devToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new IssueStatusUpdateRequest(IssueStatus.IN_PROGRESS, "No access"))))
            .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/v1/repositories/" + repoId + "/sync")
                .header("Authorization", "Bearer " + devToken))
            .andExpect(status().isForbidden());
    }
}
