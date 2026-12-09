package com.devpulse;

import com.devpulse.dto.request.*;
import com.devpulse.entity.Project;
import com.devpulse.entity.PullRequest;
import com.devpulse.entity.Repository;
import com.devpulse.entity.Role;
import com.devpulse.entity.User;
import com.devpulse.entity.enums.*;
import com.devpulse.repository.*;
import com.devpulse.service.NotificationService;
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

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.hamcrest.Matchers.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class Phase1NotificationsWorkloadAndSprintIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private UserRepository userRepository;
    @Autowired private RoleRepository roleRepository;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private ProjectRepository projectRepository;
    @Autowired private RepositoryEntityRepository repositoryEntityRepository;
    @Autowired private PullRequestRepository pullRequestRepository;
    @Autowired private NotificationService notificationService;

    private User createUser(String prefix, RoleName roleName) {
        String suffix = UUID.randomUUID().toString().substring(0, 6);
        Role role = roleRepository.findByName(roleName).orElseThrow();
        User u = new User();
        u.setUsername(prefix + "." + suffix);
        u.setEmail(prefix + "." + suffix + "@devpulse.io");
        u.setPasswordHash(passwordEncoder.encode("StrongPass123!"));
        u.setFullName(prefix.toUpperCase() + " " + suffix);
        u.setActive(true);
        u.setRoles(Set.of(role));
        return userRepository.save(u);
    }

    private String login(User user) throws Exception {
        MvcResult res = mockMvc.perform(post("/api/v1/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new LoginRequest(user.getUsername(), "StrongPass123!"))))
            .andExpect(status().isOk())
            .andReturn();
        return objectMapper.readTree(res.getResponse().getContentAsString()).get("accessToken").asText();
    }

    @Test
    void smartNotificationsWorkloadAndSprintWorkflows_ShouldEnforceRbacAndTrackRealData() throws Exception {
        User admin = createUser("adm", RoleName.ADMIN);
        User pmAlpha = createUser("pm.alpha", RoleName.PROJECT_MANAGER);
        User pmBeta = createUser("pm.beta", RoleName.PROJECT_MANAGER);
        User devOverloaded = createUser("dev.busy", RoleName.DEVELOPER);
        User devLight = createUser("dev.light", RoleName.DEVELOPER);

        String adminToken = login(admin);
        String pmAlphaToken = login(pmAlpha);
        String pmBetaToken = login(pmBeta);
        String devBusyToken = login(devOverloaded);
        String devLightToken = login(devLight);

        // 1. Create Project Alpha & Beta, assign members
        String keyAlpha = "ALP" + UUID.randomUUID().toString().substring(0, 4).toUpperCase();
        MvcResult projAlphaRes = mockMvc.perform(post("/api/v1/projects")
                .header("Authorization", "Bearer " + pmAlphaToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new ProjectRequest(
                    "Project Alpha", keyAlpha, "Primary workspace",
                    ProjectStatus.ACTIVE, LocalDate.now().minusDays(7), LocalDate.now().plusDays(30)
                ))))
            .andExpect(status().isCreated())
            .andReturn();
        long projectAlphaId = objectMapper.readTree(projAlphaRes.getResponse().getContentAsString()).get("id").asLong();

        for (User member : List.of(devOverloaded, devLight)) {
            mockMvc.perform(post("/api/v1/projects/" + projectAlphaId + "/members")
                    .header("Authorization", "Bearer " + pmAlphaToken)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(objectMapper.writeValueAsString(new ProjectMemberRequest(member.getId(), ProjectRole.DEVELOPER))))
                .andExpect(status().isCreated());
        }

        String keyBeta = "BET" + UUID.randomUUID().toString().substring(0, 4).toUpperCase();
        MvcResult projBetaRes = mockMvc.perform(post("/api/v1/projects")
                .header("Authorization", "Bearer " + pmBetaToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new ProjectRequest(
                    "Project Beta", keyBeta, "Foreign workspace",
                    ProjectStatus.ACTIVE, LocalDate.now().minusDays(3), LocalDate.now().plusDays(20)
                ))))
            .andExpect(status().isCreated())
            .andReturn();
        long projectBetaId = objectMapper.readTree(projBetaRes.getResponse().getContentAsString()).get("id").asLong();

        // 2. Create tasks in Alpha: 3 active assigned to devOverloaded (1 overdue), 1 DONE for devLight, 1 unassigned
        Long[] busyTaskIds = new Long[3];
        for (int i = 0; i < 3; i++) {
            LocalDate due = i == 0 ? LocalDate.now().minusDays(2) : LocalDate.now().plusDays(5 + i);
            MvcResult tRes = mockMvc.perform(post("/api/v1/tasks")
                    .header("Authorization", "Bearer " + pmAlphaToken)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(objectMapper.writeValueAsString(new TaskCreateRequest(
                        projectAlphaId, null, devOverloaded.getId(),
                        "Busy Task " + (i + 1), "Task details", Priority.HIGH, 4, due
                    ))))
                .andExpect(status().isCreated())
                .andReturn();
            busyTaskIds[i] = objectMapper.readTree(tRes.getResponse().getContentAsString()).get("id").asLong();
        }

        // Unassigned task in Alpha
        MvcResult unassignedRes = mockMvc.perform(post("/api/v1/tasks")
                .header("Authorization", "Bearer " + pmAlphaToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new TaskCreateRequest(
                    projectAlphaId, null, null,
                    "Backlog Unassigned Task", "Needs triage", Priority.MEDIUM, 6, LocalDate.now().plusDays(4)
                ))))
            .andExpect(status().isCreated())
            .andReturn();
        long unassignedTaskId = objectMapper.readTree(unassignedRes.getResponse().getContentAsString()).get("id").asLong();

        // Issue in Alpha to assign to sprint later
        MvcResult issueRes = mockMvc.perform(post("/api/v1/issues")
                .header("Authorization", "Bearer " + pmAlphaToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new IssueCreateRequest(
                    projectAlphaId, null, devLight.getId(),
                    "Sprint Issue Bug", "Bug to resolve in sprint",
                    IssueType.BUG, Priority.HIGH, Severity.MAJOR, LocalDate.now().plusDays(6)
                ))))
            .andExpect(status().isCreated())
            .andReturn();
        long issueId = objectMapper.readTree(issueRes.getResponse().getContentAsString()).get("id").asLong();

        // 3. Feature 1 checks: TASK_ASSIGNED notifications delivered to devOverloaded; PR review & Overdue scan deduplicate
        mockMvc.perform(get("/api/v1/notifications/unread-count")
                .header("Authorization", "Bearer " + devBusyToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.unreadCount", greaterThanOrEqualTo(3)));

        // PR review notification trigger & duplicate prevention
        Project alphaEntity = projectRepository.findById(projectAlphaId).orElseThrow();
        Repository repo = new Repository();
        repo.setProject(alphaEntity);
        repo.setName("alpha-repo");
        repo.setFullName("acme/" + keyAlpha.toLowerCase());
        repo.setProvider(GitProvider.GITHUB);
        repo.setRepoUrl("https://github.com/acme/" + keyAlpha.toLowerCase());
        repo.setSyncStatus(SyncStatus.SYNCED);
        repo = repositoryEntityRepository.save(repo);

        PullRequest pr = new PullRequest();
        pr.setRepository(repo);
        pr.setPrNumber(101);
        pr.setTitle("PR needs review");
        pr.setState(PullRequestState.OPEN);
        pr.setSourceBranch("feat/notify");
        pr.setTargetBranch("main");
        pr.setAuthor(devOverloaded);
        pr = pullRequestRepository.save(pr);

        notificationService.notifyPullRequestReviewRequired(pr);
        notificationService.notifyPullRequestReviewRequired(pr);

        int overdueCreated1 = notificationService.scanAndNotifyOverdueTasks();
        int overdueCreated2 = notificationService.scanAndNotifyOverdueTasks();
        assertTrue(overdueCreated1 >= 1);
        assertEquals(0, overdueCreated2);

        // Read, filter, cross-user protection, mark-all-read, and dismiss
        MvcResult devNotifsRes = mockMvc.perform(get("/api/v1/notifications?read=false&size=20")
                .header("Authorization", "Bearer " + devBusyToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.content", hasSize(greaterThanOrEqualTo(3))))
            .andReturn();
        long firstNotifId = objectMapper.readTree(devNotifsRes.getResponse().getContentAsString())
            .get("content").get(0).get("id").asLong();

        // Another user cannot mark or dismiss devOverloaded's notification
        mockMvc.perform(patch("/api/v1/notifications/" + firstNotifId + "/read")
                .header("Authorization", "Bearer " + devLightToken))
            .andExpect(status().isNotFound());

        mockMvc.perform(patch("/api/v1/notifications/" + firstNotifId + "/read")
                .header("Authorization", "Bearer " + devBusyToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.read").value(true));

        mockMvc.perform(delete("/api/v1/notifications/" + firstNotifId)
                .header("Authorization", "Bearer " + devBusyToken))
            .andExpect(status().isNoContent());

        mockMvc.perform(get("/api/v1/notifications?includeDismissed=true")
                .header("Authorization", "Bearer " + devBusyToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.content[?(@.id==" + firstNotifId + ")].dismissed").value(hasItem(true)));

        mockMvc.perform(patch("/api/v1/notifications/read-all")
                .header("Authorization", "Bearer " + devBusyToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.unreadCount").value(0));

        // 4. Feature 2 checks: Team Workload Distribution, configurable overloadThreshold=3, RBAC cross-project check
        mockMvc.perform(get("/api/v1/workload/summary?projectId=" + projectAlphaId + "&overloadThreshold=3")
                .header("Authorization", "Bearer " + pmAlphaToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.totalDevelopers").value(2))
            .andExpect(jsonPath("$.overloadedCount").value(1))
            .andExpect(jsonPath("$.underutilizedCount").value(1))
            .andExpect(jsonPath("$.unassignedTasksCount").value(1))
            .andExpect(jsonPath("$.developers[0].username").value(devOverloaded.getUsername()))
            .andExpect(jsonPath("$.developers[0].workloadLevel").value("OVERLOADED"))
            .andExpect(jsonPath("$.developers[0].overdueTasks").value(1))
            .andExpect(jsonPath("$.unassignedTasks[0].title").value("Backlog Unassigned Task"));

        // pmAlpha cannot inspect Project Beta workload
        mockMvc.perform(get("/api/v1/workload/summary?projectId=" + projectBetaId)
                .header("Authorization", "Bearer " + pmAlphaToken))
            .andExpect(status().isForbidden());

        // ADMIN can query globally across Alpha + Beta
        mockMvc.perform(get("/api/v1/workload/summary")
                .header("Authorization", "Bearer " + adminToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.totalAssignedTasks", greaterThanOrEqualTo(3)));

        // 5. Feature 3 checks: Agile Sprint Management, validation, conflict prevention, task/issue assignment & burndown
        // Invalid date range rejected (endDate < startDate)
        mockMvc.perform(post("/api/v1/sprints")
                .header("Authorization", "Bearer " + pmAlphaToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new SprintRequest(
                    projectAlphaId, "Bad Dates Sprint", "Invalid",
                    LocalDate.now(), LocalDate.now().minusDays(2), SprintStatus.PLANNED
                ))))
            .andExpect(status().isBadRequest());

        // Developer forbidden from creating sprints
        mockMvc.perform(post("/api/v1/sprints")
                .header("Authorization", "Bearer " + devBusyToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new SprintRequest(
                    projectAlphaId, "Unauthorized Sprint", "No perm",
                    LocalDate.now(), LocalDate.now().plusDays(7), SprintStatus.PLANNED
                ))))
            .andExpect(status().isForbidden());

        // Create Sprint 1 as ACTIVE
        MvcResult sprint1Res = mockMvc.perform(post("/api/v1/sprints")
                .header("Authorization", "Bearer " + pmAlphaToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new SprintRequest(
                    projectAlphaId, "Sprint 1", "Deliver core alerts & workload",
                    LocalDate.now().minusDays(2), LocalDate.now().plusDays(5), SprintStatus.ACTIVE
                ))))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.status").value("ACTIVE"))
            .andReturn();
        long sprint1Id = objectMapper.readTree(sprint1Res.getResponse().getContentAsString()).get("id").asLong();

        // Creating a second ACTIVE sprint in same project is blocked
        mockMvc.perform(post("/api/v1/sprints")
                .header("Authorization", "Bearer " + pmAlphaToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new SprintRequest(
                    projectAlphaId, "Conflicting Active Sprint", "Should fail",
                    LocalDate.now(), LocalDate.now().plusDays(7), SprintStatus.ACTIVE
                ))))
            .andExpect(status().isBadRequest());

        // Assign 2 tasks + 1 issue to Sprint 1
        mockMvc.perform(post("/api/v1/sprints/" + sprint1Id + "/tasks")
                .header("Authorization", "Bearer " + pmAlphaToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new SprintTaskAssignRequest(
                    List.of(busyTaskIds[0], unassignedTaskId),
                    List.of(issueId)
                ))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.totalTasks").value(3))
            .andExpect(jsonPath("$.remainingTasks").value(3));

        // Transition one sprint task to DONE -> verify completion percentage & burndown update
        mockMvc.perform(patch("/api/v1/tasks/" + busyTaskIds[0] + "/status")
                .header("Authorization", "Bearer " + devBusyToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new TaskStatusUpdateRequest(TaskStatus.DONE, 4))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("DONE"));

        MvcResult burndownRes = mockMvc.perform(get("/api/v1/sprints/" + sprint1Id + "/burndown")
                .header("Authorization", "Bearer " + pmAlphaToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.totalTasks").value(3))
            .andExpect(jsonPath("$.completedTasks").value(1))
            .andExpect(jsonPath("$.remainingTasks").value(2))
            .andExpect(jsonPath("$.points", hasSize(8)))
            .andReturn();
        JsonNode burndownJson = objectMapper.readTree(burndownRes.getResponse().getContentAsString());
        assertTrue(burndownJson.get("completionPercentage").asDouble() > 30.0);

        // Move unassigned task back to backlog
        mockMvc.perform(patch("/api/v1/sprints/tasks/" + unassignedTaskId + "/move")
                .header("Authorization", "Bearer " + pmAlphaToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new SprintTaskMoveRequest(null))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.sprintId").value(nullValue()));

        // Complete Sprint 1 -> PLANNED transition back is rejected
        mockMvc.perform(patch("/api/v1/sprints/" + sprint1Id + "/status")
                .header("Authorization", "Bearer " + pmAlphaToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new SprintStatusUpdateRequest(SprintStatus.COMPLETED))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("COMPLETED"));

        mockMvc.perform(patch("/api/v1/sprints/" + sprint1Id + "/status")
                .header("Authorization", "Bearer " + pmAlphaToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new SprintStatusUpdateRequest(SprintStatus.PLANNED))))
            .andExpect(status().isBadRequest());
    }
}
