package com.devpulse.service;

import com.devpulse.dto.request.*;
import com.devpulse.entity.Project;
import com.devpulse.entity.Repository;
import com.devpulse.entity.Role;
import com.devpulse.entity.User;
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

import java.util.Set;
import java.util.UUID;

import static org.hamcrest.Matchers.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class CodeQualityServiceAndGateTest {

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
    private ProjectRepository projectRepository;

    @Autowired
    private RepositoryEntityRepository repositoryEntityRepository;

    @Autowired
    private ActivityLogRepository activityLogRepository;

    private User createUser(String prefix, RoleName roleName) {
        String suffix = UUID.randomUUID().toString().substring(0, 6);
        Role role = roleRepository.findByName(roleName).orElseThrow();
        User u = new User();
        u.setUsername(prefix + "." + suffix);
        u.setEmail(prefix + "." + suffix + "@devpulse.io");
        u.setPasswordHash(passwordEncoder.encode("StrongPass#123"));
        u.setFullName(prefix + " " + suffix);
        u.setActive(true);
        u.setRoles(Set.of(role));
        return userRepository.save(u);
    }

    private String loginAndGetToken(String username) throws Exception {
        MvcResult res = mockMvc.perform(post("/api/v1/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new LoginRequest(username, "StrongPass#123"))))
            .andExpect(status().isOk())
            .andReturn();
        return objectMapper.readTree(res.getResponse().getContentAsString()).get("accessToken").asText();
    }

    @Test
    void endToEndCodeQualityIssuesDebtGatesAndRbacEnforcement() throws Exception {
        User pm = createUser("cq.pm", RoleName.PROJECT_MANAGER);
        User assignedDev = createUser("cq.dev", RoleName.DEVELOPER);
        User viewerUser = createUser("cq.viewer", RoleName.DEVELOPER);
        User outsiderDev = createUser("cq.outsider", RoleName.DEVELOPER);

        String pmToken = loginAndGetToken(pm.getUsername());
        String devToken = loginAndGetToken(assignedDev.getUsername());
        String viewerToken = loginAndGetToken(viewerUser.getUsername());
        String outsiderToken = loginAndGetToken(outsiderDev.getUsername());

        // Create project as PM
        String key = "CQ" + UUID.randomUUID().toString().substring(0, 4).toUpperCase();
        MvcResult projRes = mockMvc.perform(post("/api/v1/projects")
                .header("Authorization", "Bearer " + pmToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new ProjectRequest(
                    "Code Quality Core", key, "Quality suite project", ProjectStatus.ACTIVE, null, null
                ))))
            .andExpect(status().isCreated())
            .andReturn();
        long projectId = objectMapper.readTree(projRes.getResponse().getContentAsString()).get("id").asLong();

        // Add assignedDev as DEVELOPER and viewerUser as VIEWER
        mockMvc.perform(post("/api/v1/projects/" + projectId + "/members")
                .header("Authorization", "Bearer " + pmToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new ProjectMemberRequest(assignedDev.getId(), ProjectRole.DEVELOPER))))
            .andExpect(status().isCreated());

        mockMvc.perform(post("/api/v1/projects/" + projectId + "/members")
                .header("Authorization", "Bearer " + pmToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new ProjectMemberRequest(viewerUser.getId(), ProjectRole.VIEWER))))
            .andExpect(status().isCreated());

        Project project = projectRepository.findById(projectId).orElseThrow();
        Repository repo = new Repository();
        repo.setProject(project);
        repo.setName("core-service");
        repo.setFullName("acme/core-service-" + key.toLowerCase());
        repo.setProvider(GitProvider.GITHUB);
        repo.setRepoUrl("https://github.com/acme/core-service-" + key.toLowerCase());
        repo.setDefaultBranch("main");
        repo.setPrimaryLanguage("Java");
        repo.setSyncStatus(SyncStatus.SYNCED);
        repo = repositoryEntityRepository.save(repo);

        // Before analysis: dashboard reports hasAnalysisData=false, overallQualityScore=null, NOT_EVALUATED gate
        mockMvc.perform(get("/api/v1/quality/dashboard").param("projectId", String.valueOf(projectId))
                .header("Authorization", "Bearer " + devToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.hasAnalysisData").value(false))
            .andExpect(jsonPath("$.overallQualityScore").value(nullValue()))
            .andExpect(jsonPath("$.qualityGateStatus").value("NOT_EVALUATED"));

        // Non-member outsider blocked (403)
        mockMvc.perform(get("/api/v1/quality/dashboard").param("projectId", String.valueOf(projectId))
                .header("Authorization", "Bearer " + outsiderToken))
            .andExpect(status().isForbidden());

        // Developer blocked from importing static analysis or updating quality gate (403)
        String pmdXml = """
            <pmd version="7.0">
              <file name="src/main/java/com/acme/Payment.java">
                <violation beginline="52" rule="AvoidHardcodedSecret" ruleset="Security" priority="1">Critical security flaw</violation>
                <violation beginline="88" rule="UnusedPrivateMethod" ruleset="Best Practices" priority="3">Remove unused helper</violation>
              </file>
            </pmd>
            """;

        StaticAnalysisImportRequest importReq = new StaticAnalysisImportRequest(
            projectId, repo.getId(), AnalysisProvider.PMD, "Java", "main", 2500, pmdXml
        );

        mockMvc.perform(post("/api/v1/quality/analyses/import")
                .header("Authorization", "Bearer " + devToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(importReq)))
            .andExpect(status().isForbidden());

        mockMvc.perform(put("/api/v1/quality/projects/" + projectId + "/quality-gate")
                .header("Authorization", "Bearer " + devToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new QualityGateConfigRequest(0, 5, 70.0, 5.0, null, true))))
            .andExpect(status().isForbidden());

        // Invalid report content rejected cleanly (400)
        mockMvc.perform(post("/api/v1/quality/analyses/import")
                .header("Authorization", "Bearer " + pmToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new StaticAnalysisImportRequest(
                    projectId, repo.getId(), AnalysisProvider.PMD, "Java", "main", 2500, "<broken>"
                ))))
            .andExpect(status().isBadRequest());

        // PM imports valid PMD report -> creates snapshot + 2 code issues + gate evaluates to FAILED (1 critical > 0)
        mockMvc.perform(post("/api/v1/quality/analyses/import")
                .header("Authorization", "Bearer " + pmToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(importReq)))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.totalIssues").value(2))
            .andExpect(jsonPath("$.qualityGateStatus").value("FAILED"));

        // Dashboard shows real analyzed metrics & unavailable coverage cleanly distinguished from 0
        mockMvc.perform(get("/api/v1/quality/dashboard").param("projectId", String.valueOf(projectId))
                .header("Authorization", "Bearer " + devToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.hasAnalysisData").value(true))
            .andExpect(jsonPath("$.overallQualityScore").isNumber())
            .andExpect(jsonPath("$.totalCodeIssues").value(2))
            .andExpect(jsonPath("$.testCoveragePercentage").value(nullValue()))
            .andExpect(jsonPath("$.qualityGateStatus").value("FAILED"))
            .andExpect(jsonPath("$.repositoryComparison", hasSize(1)));

        // List code issues filtered by CRITICAL
        MvcResult issuesRes = mockMvc.perform(get("/api/v1/quality/issues")
                .param("projectId", String.valueOf(projectId))
                .param("severity", "CRITICAL")
                .header("Authorization", "Bearer " + devToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.content", hasSize(1)))
            .andReturn();
        long criticalIssueId = objectMapper.readTree(issuesRes.getResponse().getContentAsString())
            .get("content").get(0).get("id").asLong();

        // VIEWER blocked from assigning or resolving code issue (403)
        mockMvc.perform(patch("/api/v1/quality/issues/" + criticalIssueId + "/assign")
                .header("Authorization", "Bearer " + viewerToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new CodeIssueAssignRequest(assignedDev.getId()))))
            .andExpect(status().isForbidden());

        // Contributor assignedDev can assign and resolve critical issue
        mockMvc.perform(patch("/api/v1/quality/issues/" + criticalIssueId + "/assign")
                .header("Authorization", "Bearer " + devToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new CodeIssueAssignRequest(assignedDev.getId()))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.assigneeId").value(assignedDev.getId()));

        mockMvc.perform(patch("/api/v1/quality/issues/" + criticalIssueId + "/status")
                .header("Authorization", "Bearer " + devToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new CodeIssueStatusUpdateRequest(
                    CodeIssueStatus.RESOLVED, "Replaced with KMS secret injection"
                ))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("RESOLVED"));

        // Verify resolution history recorded on code issue detail endpoint
        mockMvc.perform(get("/api/v1/quality/issues/" + criticalIssueId)
                .header("Authorization", "Bearer " + devToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.resolutionHistory", hasSize(greaterThanOrEqualTo(2))));

        // Quality gate now passes once critical issue resolved (when coverage is unset/null so only critical/high thresholds apply)
        mockMvc.perform(put("/api/v1/quality/projects/" + projectId + "/quality-gate")
                .header("Authorization", "Bearer " + pmToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new QualityGateConfigRequest(0, 5, null, null, null, false))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("PASSED"));

        // Technical Debt workflow: create, assign, update status & verify summary
        MvcResult debtRes = mockMvc.perform(post("/api/v1/quality/debt/records")
                .header("Authorization", "Bearer " + devToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new TechnicalDebtCreateRequest(
                    projectId, repo.getId(), null, assignedDev.getId(),
                    "Modularize payment gateway adapter", "Split monolithic handler",
                    "Java", CodeIssueSeverity.HIGH, "MAINTAINABILITY", 90, true, "Target sprint 12"
                ))))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.estimated").value(true))
            .andExpect(jsonPath("$.remainingMinutes").value(90))
            .andReturn();
        long debtId = objectMapper.readTree(debtRes.getResponse().getContentAsString()).get("id").asLong();

        mockMvc.perform(patch("/api/v1/quality/debt/records/" + debtId + "/status")
                .header("Authorization", "Bearer " + devToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new TechnicalDebtUpdateRequest(
                    TechnicalDebtStatus.RESOLVED, 0, "Completed refactor"
                ))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.remediationStatus").value("RESOLVED"))
            .andExpect(jsonPath("$.remainingMinutes").value(0));

        mockMvc.perform(get("/api/v1/quality/debt/summary").param("projectId", String.valueOf(projectId))
                .header("Authorization", "Bearer " + devToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.hasData").value(true))
            .andExpect(jsonPath("$.resolvedDebtMinutes").value(90))
            .andExpect(jsonPath("$.outstandingDebtMinutes").value(0));

        // SonarQube configuration never echoes tokens back
        mockMvc.perform(put("/api/v1/quality/projects/" + projectId + "/integration")
                .header("Authorization", "Bearer " + pmToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new SonarIntegrationConfigRequest(
                    AnalysisProvider.SONARQUBE, "https://sonar.example.com", "core-key",
                    null, "main", "secret-sonar-token-999", false, false, true
                ))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.hasToken").value(true))
            .andExpect(jsonPath("$.tokenSource").value("ENCRYPTED_PROJECT_TOKEN"))
            .andExpect(content().string(not(containsString("secret-sonar-token-999"))));

        // Audit logs capture quality gate updates, report import, issue updates, debt updates, and unauthorized access
        var actions = activityLogRepository.findAll().stream()
            .map(a -> a.getAction())
            .toList();
        assertTrue(actions.contains("STATIC_ANALYSIS_IMPORTED"));
        assertTrue(actions.contains("QUALITY_GATE_UPDATED"));
        assertTrue(actions.contains("CODE_ISSUE_STATUS_UPDATED"));
        assertTrue(actions.contains("TECH_DEBT_CREATED"));
        assertTrue(actions.contains("SONAR_INTEGRATION_UPDATED"));
        assertTrue(actions.contains("UNAUTHORIZED_ACCESS"));
    }

    @Test
    void adminShouldAccessUnscopedQualityEndpointsGloballyWhileNonAdminRemainsScoped() throws Exception {
        User admin = createUser("cq.admin", RoleName.ADMIN);
        User pmA = createUser("cq.pmA", RoleName.PROJECT_MANAGER);
        User pmB = createUser("cq.pmB", RoleName.PROJECT_MANAGER);
        User partialDev = createUser("cq.partial", RoleName.DEVELOPER);
        User outsiderDev = createUser("cq.other", RoleName.DEVELOPER);

        String adminToken = loginAndGetToken(admin.getUsername());
        String pmAToken = loginAndGetToken(pmA.getUsername());
        String pmBToken = loginAndGetToken(pmB.getUsername());
        String partialDevToken = loginAndGetToken(partialDev.getUsername());
        String outsiderToken = loginAndGetToken(outsiderDev.getUsername());

        // Unscoped ADMIN queries succeed even before any analysis data or projects exist for this admin
        mockMvc.perform(get("/api/v1/quality/dashboard").param("period", "WEEKLY")
                .header("Authorization", "Bearer " + adminToken))
            .andExpect(status().isOk());

        mockMvc.perform(get("/api/v1/quality/issues").param("page", "0").param("size", "15")
                .header("Authorization", "Bearer " + adminToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.content").isArray());

        mockMvc.perform(get("/api/v1/quality/debt/summary").param("period", "WEEKLY")
                .header("Authorization", "Bearer " + adminToken))
            .andExpect(status().isOk());

        mockMvc.perform(get("/api/v1/quality/debt/records").param("page", "0").param("size", "12")
                .header("Authorization", "Bearer " + adminToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.content").isArray());

        // Create Project A (owned by pmA, admin is NOT owner/member) and Project B (owned by pmB)
        String keyA = "GA" + UUID.randomUUID().toString().substring(0, 4).toUpperCase();
        MvcResult projResA = mockMvc.perform(post("/api/v1/projects")
                .header("Authorization", "Bearer " + pmAToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new ProjectRequest(
                    "Global Project A", keyA, "Alpha", ProjectStatus.ACTIVE, null, null
                ))))
            .andExpect(status().isCreated())
            .andReturn();
        long projectAId = objectMapper.readTree(projResA.getResponse().getContentAsString()).get("id").asLong();

        String keyB = "GB" + UUID.randomUUID().toString().substring(0, 4).toUpperCase();
        MvcResult projResB = mockMvc.perform(post("/api/v1/projects")
                .header("Authorization", "Bearer " + pmBToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new ProjectRequest(
                    "Global Project B", keyB, "Beta", ProjectStatus.ACTIVE, null, null
                ))))
            .andExpect(status().isCreated())
            .andReturn();
        long projectBId = objectMapper.readTree(projResB.getResponse().getContentAsString()).get("id").asLong();

        // Assign partialDev ONLY to Project A (no access to Project B)
        mockMvc.perform(post("/api/v1/projects/" + projectAId + "/members")
                .header("Authorization", "Bearer " + pmAToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new ProjectMemberRequest(partialDev.getId(), ProjectRole.DEVELOPER))))
            .andExpect(status().isCreated());

        Project projectA = projectRepository.findById(projectAId).orElseThrow();
        Repository repoA = new Repository();
        repoA.setProject(projectA);
        repoA.setName("alpha-svc");
        repoA.setFullName("acme/alpha-svc-" + keyA.toLowerCase());
        repoA.setProvider(GitProvider.GITHUB);
        repoA.setRepoUrl("https://github.com/acme/alpha-svc-" + keyA.toLowerCase());
        repoA.setDefaultBranch("main");
        repoA.setPrimaryLanguage("Java");
        repoA.setSyncStatus(SyncStatus.SYNCED);
        repoA = repositoryEntityRepository.save(repoA);

        Project projectB = projectRepository.findById(projectBId).orElseThrow();
        Repository repoB = new Repository();
        repoB.setProject(projectB);
        repoB.setName("beta-web");
        repoB.setFullName("acme/beta-web-" + keyB.toLowerCase());
        repoB.setProvider(GitProvider.GITHUB);
        repoB.setRepoUrl("https://github.com/acme/beta-web-" + keyB.toLowerCase());
        repoB.setDefaultBranch("main");
        repoB.setPrimaryLanguage("JavaScript");
        repoB.setSyncStatus(SyncStatus.SYNCED);
        repoB = repositoryEntityRepository.save(repoB);

        // Import distinguishable analysis snapshots/issues and technical debt into Project A and Project B
        String csXml = """
            <checkstyle version="10.12">
              <file name="src/main/java/Alpha.java">
                <error line="10" severity="error" message="Checkstyle alpha defect" source="UnusedImports"/>
              </file>
            </checkstyle>
            """;
        mockMvc.perform(post("/api/v1/quality/analyses/import")
                .header("Authorization", "Bearer " + pmAToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new StaticAnalysisImportRequest(
                    projectAId, repoA.getId(), AnalysisProvider.CHECKSTYLE, "Java", "main", 500, csXml
                ))))
            .andExpect(status().isCreated());

        mockMvc.perform(post("/api/v1/quality/debt/records")
                .header("Authorization", "Bearer " + pmAToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new TechnicalDebtCreateRequest(
                    projectAId, repoA.getId(), null, null,
                    "Refactor Alpha service", "Reduce complexity",
                    "Java", CodeIssueSeverity.HIGH, "MAINTAINABILITY", 45, true, "Alpha sprint debt"
                ))))
            .andExpect(status().isCreated());

        String eslintJson = """
            [
              {
                "filePath": "src/pages/Beta.jsx",
                "messages": [
                  {"ruleId": "react-hooks/exhaustive-deps", "severity": 2, "message": "Beta missing hook dep", "line": 18},
                  {"ruleId": "no-unused-vars", "severity": 1, "message": "Beta unused state", "line": 24}
                ]
              }
            ]
            """;
        mockMvc.perform(post("/api/v1/quality/analyses/import")
                .header("Authorization", "Bearer " + pmBToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new StaticAnalysisImportRequest(
                    projectBId, repoB.getId(), AnalysisProvider.ESLINT, "JavaScript", "main", 800, eslintJson
                ))))
            .andExpect(status().isCreated());

        mockMvc.perform(post("/api/v1/quality/debt/records")
                .header("Authorization", "Bearer " + pmBToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new TechnicalDebtCreateRequest(
                    projectBId, repoB.getId(), null, null,
                    "Refactor Beta module", "Split bundle chunks",
                    "JavaScript", CodeIssueSeverity.MEDIUM, "MAINTAINABILITY", 75, true, "Beta sprint debt"
                ))))
            .andExpect(status().isCreated());

        // ADMIN unscoped calls include data from BOTH Project A and Project B (despite admin not owning/belonging to either)
        mockMvc.perform(get("/api/v1/quality/dashboard").param("period", "WEEKLY")
                .header("Authorization", "Bearer " + adminToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.hasAnalysisData").value(true))
            .andExpect(jsonPath("$.totalCodeIssues", greaterThanOrEqualTo(3)))
            .andExpect(jsonPath("$.repositoryComparison[*].repositoryId",
                hasItems(repoA.getId().intValue(), repoB.getId().intValue())));

        mockMvc.perform(get("/api/v1/quality/issues").param("page", "0").param("size", "25")
                .header("Authorization", "Bearer " + adminToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.totalElements", greaterThanOrEqualTo(3)))
            .andExpect(jsonPath("$.content[*].projectId", hasItems((int) projectAId, (int) projectBId)))
            .andExpect(jsonPath("$.content[*].title",
                hasItems("Checkstyle alpha defect", "Beta missing hook dep", "Beta unused state")));

        mockMvc.perform(get("/api/v1/quality/debt/summary").param("period", "WEEKLY")
                .header("Authorization", "Bearer " + adminToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.hasData").value(true))
            .andExpect(jsonPath("$.outstandingDebtMinutes", greaterThanOrEqualTo(120)))
            .andExpect(jsonPath("$.debtByRepository[*].repositoryId",
                hasItems(repoA.getId().intValue(), repoB.getId().intValue())));

        mockMvc.perform(get("/api/v1/quality/debt/records").param("page", "0").param("size", "25")
                .header("Authorization", "Bearer " + adminToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.totalElements", greaterThanOrEqualTo(2)))
            .andExpect(jsonPath("$.content[*].projectId", hasItems((int) projectAId, (int) projectBId)))
            .andExpect(jsonPath("$.content[*].title", hasItems("Refactor Alpha service", "Refactor Beta module")));

        // Explicit projectId and repositoryId filters continue working for ADMIN
        mockMvc.perform(get("/api/v1/quality/dashboard")
                .param("projectId", String.valueOf(projectBId))
                .param("repositoryId", String.valueOf(repoB.getId()))
                .header("Authorization", "Bearer " + adminToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.hasAnalysisData").value(true))
            .andExpect(jsonPath("$.totalCodeIssues").value(2));

        mockMvc.perform(get("/api/v1/quality/issues")
                .param("projectId", String.valueOf(projectAId))
                .param("repositoryId", String.valueOf(repoA.getId()))
                .header("Authorization", "Bearer " + adminToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.totalElements").value(1))
            .andExpect(jsonPath("$.content[0].title").value("Checkstyle alpha defect"));

        // Partial-membership DEVELOPER (assigned ONLY to Project A) sees Project A data unscoped and NEVER Project B data
        mockMvc.perform(get("/api/v1/quality/dashboard").param("period", "WEEKLY")
                .header("Authorization", "Bearer " + partialDevToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.hasAnalysisData").value(true))
            .andExpect(jsonPath("$.totalCodeIssues").value(1))
            .andExpect(jsonPath("$.repositoryComparison", hasSize(1)))
            .andExpect(jsonPath("$.repositoryComparison[0].repositoryId").value(repoA.getId().intValue()));

        mockMvc.perform(get("/api/v1/quality/issues").param("page", "0").param("size", "15")
                .header("Authorization", "Bearer " + partialDevToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.totalElements").value(1))
            .andExpect(jsonPath("$.content[0].projectId").value((int) projectAId))
            .andExpect(jsonPath("$.content[0].title").value("Checkstyle alpha defect"))
            .andExpect(jsonPath("$.content[*].projectId", not(hasItem((int) projectBId))));

        mockMvc.perform(get("/api/v1/quality/debt/summary").param("period", "WEEKLY")
                .header("Authorization", "Bearer " + partialDevToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.hasData").value(true))
            .andExpect(jsonPath("$.outstandingDebtMinutes").value(45))
            .andExpect(jsonPath("$.debtByRepository", hasSize(1)))
            .andExpect(jsonPath("$.debtByRepository[0].repositoryId").value(repoA.getId().intValue()));

        mockMvc.perform(get("/api/v1/quality/debt/records").param("page", "0").param("size", "12")
                .header("Authorization", "Bearer " + partialDevToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.totalElements").value(1))
            .andExpect(jsonPath("$.content[0].projectId").value((int) projectAId))
            .andExpect(jsonPath("$.content[0].title").value("Refactor Alpha service"))
            .andExpect(jsonPath("$.content[*].projectId", not(hasItem((int) projectBId))));

        // Partial-membership DEVELOPER blocked from explicit Project B / Repo B access
        mockMvc.perform(get("/api/v1/quality/dashboard").param("projectId", String.valueOf(projectBId))
                .header("Authorization", "Bearer " + partialDevToken))
            .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/v1/quality/issues").param("repositoryId", String.valueOf(repoB.getId()))
                .header("Authorization", "Bearer " + partialDevToken))
            .andExpect(status().isForbidden());

        // Unrelated non-ADMIN developer sees zero projects/issues/debt unscoped and gets 403 on explicit projectId/repositoryId
        mockMvc.perform(get("/api/v1/quality/dashboard")
                .header("Authorization", "Bearer " + outsiderToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.hasAnalysisData").value(false));

        mockMvc.perform(get("/api/v1/quality/issues")
                .header("Authorization", "Bearer " + outsiderToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.totalElements").value(0));

        mockMvc.perform(get("/api/v1/quality/debt/summary")
                .header("Authorization", "Bearer " + outsiderToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.hasData").value(false));

        mockMvc.perform(get("/api/v1/quality/debt/records")
                .header("Authorization", "Bearer " + outsiderToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.totalElements").value(0));

        mockMvc.perform(get("/api/v1/quality/dashboard").param("projectId", String.valueOf(projectAId))
                .header("Authorization", "Bearer " + outsiderToken))
            .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/v1/quality/issues").param("repositoryId", String.valueOf(repoA.getId()))
                .header("Authorization", "Bearer " + outsiderToken))
            .andExpect(status().isForbidden());
    }
}
