package com.devpulse.security;

import com.devpulse.dto.request.*;
import com.devpulse.entity.Role;
import com.devpulse.entity.User;
import com.devpulse.entity.enums.*;
import com.devpulse.repository.ActivityLogRepository;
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
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.Set;
import java.util.UUID;

import static org.hamcrest.Matchers.*;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class RbacAndTeamManagementIntegrationTest {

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

    @Autowired
    private ActivityLogRepository activityLogRepository;

    private User createUser(String prefix, RoleName roleName, boolean active) {
        String suffix = UUID.randomUUID().toString().substring(0, 6);
        Role role = roleRepository.findByName(roleName).orElseThrow();
        User u = new User();
        u.setUsername(prefix + "." + suffix);
        u.setEmail(prefix + "." + suffix + "@devpulse.io");
        u.setPasswordHash(passwordEncoder.encode("StrongPass123!"));
        u.setFullName(prefix.toUpperCase() + " " + suffix);
        u.setActive(active);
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

    private long createProject(String token, String key) throws Exception {
        ProjectRequest req = new ProjectRequest(
            "Project " + key, key, "RBAC test project", ProjectStatus.ACTIVE,
            LocalDate.now(), LocalDate.now().plusDays(30)
        );
        MvcResult res = mockMvc.perform(post("/api/v1/projects")
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(req)))
            .andExpect(status().isCreated())
            .andReturn();
        return objectMapper.readTree(res.getResponse().getContentAsString()).get("id").asLong();
    }

    @Test
    void rbacTeamMembershipAndAuditTrail_ShouldEnforceStrictRoleAndProjectBoundaries() throws Exception {
        User admin = createUser("adm", RoleName.ADMIN, true);
        User pmAlpha = createUser("pma", RoleName.PROJECT_MANAGER, true);
        User pmBeta = createUser("pmb", RoleName.PROJECT_MANAGER, true);
        User dev = createUser("dev", RoleName.DEVELOPER, true);
        User viewer = createUser("view", RoleName.DEVELOPER, true);
        User targetUser = createUser("tgt", RoleName.DEVELOPER, true);

        String adminToken = login(admin);
        String pmAlphaToken = login(pmAlpha);
        String pmBetaToken = login(pmBeta);
        String devToken = login(dev);
        String viewerToken = login(viewer);

        String keyA = "AL" + UUID.randomUUID().toString().substring(0, 4).toUpperCase();
        String keyB = "BT" + UUID.randomUUID().toString().substring(0, 4).toUpperCase();
        long projectAlphaId = createProject(pmAlphaToken, keyA);
        long projectBetaId = createProject(pmBetaToken, keyB);

        // 1. Cross-project isolation for PROJECT_MANAGER (PM Alpha cannot view/modify PM Beta's project)
        mockMvc.perform(get("/api/v1/projects/" + projectBetaId)
                .header("Authorization", "Bearer " + pmAlphaToken))
            .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/v1/projects/" + projectBetaId + "/members")
                .header("Authorization", "Bearer " + pmAlphaToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new ProjectMemberRequest(dev.getId(), ProjectRole.DEVELOPER))))
            .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/v1/projects/" + projectBetaId + "/health")
                .header("Authorization", "Bearer " + pmAlphaToken))
            .andExpect(status().isForbidden());

        // 2. ADMIN has global visibility across all projects, admin users, and audit logs
        mockMvc.perform(get("/api/v1/projects/" + projectBetaId)
                .header("Authorization", "Bearer " + adminToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.projectKey").value(keyB));

        mockMvc.perform(get("/api/v1/admin/users?search=" + targetUser.getUsername())
                .header("Authorization", "Bearer " + adminToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.content[0].username").value(targetUser.getUsername()));

        // 3. DEVELOPER is denied ADMIN endpoints and global audit log endpoint (403)
        mockMvc.perform(get("/api/v1/admin/users")
                .header("Authorization", "Bearer " + devToken))
            .andExpect(status().isForbidden());

        mockMvc.perform(put("/api/v1/admin/users/" + targetUser.getId() + "/role")
                .header("Authorization", "Bearer " + devToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new UpdateAdminUserRoleRequest(RoleName.ADMIN, null))))
            .andExpect(status().isForbidden());

        mockMvc.perform(patch("/api/v1/admin/users/" + targetUser.getId() + "/status")
                .header("Authorization", "Bearer " + devToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new UpdateUserStatusRequest(false))))
            .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/v1/activity-logs")
                .header("Authorization", "Bearer " + devToken))
            .andExpect(status().isForbidden());

        // 4. ADMIN updates role + deactivates/reactivates targetUser cleanly
        mockMvc.perform(put("/api/v1/admin/users/" + targetUser.getId() + "/role")
                .header("Authorization", "Bearer " + adminToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new UpdateAdminUserRoleRequest(RoleName.PROJECT_MANAGER, null))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.roles", hasItem("PROJECT_MANAGER")));

        mockMvc.perform(patch("/api/v1/admin/users/" + targetUser.getId() + "/status")
                .header("Authorization", "Bearer " + adminToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new UpdateUserStatusRequest(false))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.active").value(false));

        // Deactivated user cannot be added to project
        mockMvc.perform(post("/api/v1/projects/" + projectAlphaId + "/members")
                .header("Authorization", "Bearer " + pmAlphaToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new ProjectMemberRequest(targetUser.getId(), ProjectRole.DEVELOPER))))
            .andExpect(status().isBadRequest());

        // Reactivate targetUser
        mockMvc.perform(patch("/api/v1/admin/users/" + targetUser.getId() + "/status")
                .header("Authorization", "Bearer " + adminToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new UpdateUserStatusRequest(true))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.active").value(true));

        // 5. Project membership: Add developer & viewer, duplicate prevention, invalid IDs
        mockMvc.perform(post("/api/v1/projects/" + projectAlphaId + "/members")
                .header("Authorization", "Bearer " + pmAlphaToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new ProjectMemberRequest(dev.getId(), ProjectRole.DEVELOPER))))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.projectRole").value("DEVELOPER"));

        mockMvc.perform(post("/api/v1/projects/" + projectAlphaId + "/members")
                .header("Authorization", "Bearer " + pmAlphaToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new ProjectMemberRequest(dev.getId(), ProjectRole.DEVELOPER))))
            .andExpect(status().isConflict());

        mockMvc.perform(post("/api/v1/projects/999999/members")
                .header("Authorization", "Bearer " + adminToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new ProjectMemberRequest(dev.getId(), ProjectRole.DEVELOPER))))
            .andExpect(status().isNotFound());

        mockMvc.perform(post("/api/v1/projects/" + projectAlphaId + "/members")
                .header("Authorization", "Bearer " + pmAlphaToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new ProjectMemberRequest(999999L, ProjectRole.DEVELOPER))))
            .andExpect(status().isNotFound());

        // Add VIEWER to Alpha: can read project, blocked from writing issue
        mockMvc.perform(post("/api/v1/projects/" + projectAlphaId + "/members")
                .header("Authorization", "Bearer " + pmAlphaToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new ProjectMemberRequest(viewer.getId(), ProjectRole.VIEWER))))
            .andExpect(status().isCreated());

        mockMvc.perform(get("/api/v1/projects/" + projectAlphaId)
                .header("Authorization", "Bearer " + viewerToken))
            .andExpect(status().isOk());

        IssueCreateRequest viewerWriteReq = new IssueCreateRequest(
            projectAlphaId, null, null, "Viewer issue attempt", "Should fail",
            IssueType.BUG, Priority.LOW, Severity.MINOR, null
        );
        mockMvc.perform(post("/api/v1/issues")
                .header("Authorization", "Bearer " + viewerToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(viewerWriteReq)))
            .andExpect(status().isForbidden());

        // 6. Developer sees Alpha in /projects & /team/members, sees only self in /analytics/developers, blocked from Beta
        mockMvc.perform(get("/api/v1/projects")
                .header("Authorization", "Bearer " + devToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.content[*].id", hasItem((int) projectAlphaId)))
            .andExpect(jsonPath("$.content[*].id", not(hasItem((int) projectBetaId))));

        mockMvc.perform(get("/api/v1/team/members?search=" + dev.getUsername())
                .header("Authorization", "Bearer " + devToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.content[0].assignedProjects[*].projectId", hasItem((int) projectAlphaId)))
            .andExpect(jsonPath("$.content[0].assignedProjects[*].projectId", not(hasItem((int) projectBetaId))));

        mockMvc.perform(get("/api/v1/analytics/developers")
                .header("Authorization", "Bearer " + devToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.developers", hasSize(1)))
            .andExpect(jsonPath("$.developers[0].username").value(dev.getUsername()));

        mockMvc.perform(get("/api/v1/dashboard/summary?projectId=" + projectBetaId)
                .header("Authorization", "Bearer " + devToken))
            .andExpect(status().isForbidden());

        // 7. Remove Developer from Alpha and confirm immediate access revocation
        mockMvc.perform(delete("/api/v1/projects/" + projectAlphaId + "/members/" + dev.getId())
                .header("Authorization", "Bearer " + pmAlphaToken))
            .andExpect(status().isNoContent());

        mockMvc.perform(get("/api/v1/projects/" + projectAlphaId)
                .header("Authorization", "Bearer " + devToken))
            .andExpect(status().isForbidden());

        // 8. Verify Audit Logs recorded ROLES_UPDATED, USER_DEACTIVATED, USER_ACTIVATED, MEMBER_ADDED, MEMBER_REMOVED, UNAUTHORIZED_ACCESS
        MvcResult auditRes = mockMvc.perform(get("/api/v1/activity-logs?size=50")
                .header("Authorization", "Bearer " + adminToken))
            .andExpect(status().isOk())
            .andReturn();
        JsonNode auditContent = objectMapper.readTree(auditRes.getResponse().getContentAsString()).get("content");
        java.util.Set<String> recordedActions = new java.util.HashSet<>();
        for (JsonNode entry : auditContent) {
            recordedActions.add(entry.get("action").asText());
        }
        assertTrue(recordedActions.contains("ROLES_UPDATED"));
        assertTrue(recordedActions.contains("USER_DEACTIVATED"));
        assertTrue(recordedActions.contains("USER_ACTIVATED"));
        assertTrue(recordedActions.contains("MEMBER_ADDED"));
        assertTrue(recordedActions.contains("MEMBER_REMOVED"));
        assertTrue(recordedActions.contains("UNAUTHORIZED_ACCESS"));
    }
}
