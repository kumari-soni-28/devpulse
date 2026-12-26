package com.devpulse.seed;

import com.devpulse.DevPulseApplication;
import com.devpulse.config.AppProperties;
import com.devpulse.entity.*;
import com.devpulse.entity.enums.*;
import com.devpulse.repository.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(properties = {
    "spring.datasource.url=jdbc:h2:mem:devpulse_seeder_safety_test;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DEFAULT_NULL_ORDERING=HIGH",
    "devpulse.demo-seed.enabled=false",
    "devpulse.demo-seed.default-password="
})
@ActiveProfiles("test")
class DevDemoDataSeederSafetyTest {

    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private RoleRepository roleRepository;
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

    private DevDemoDataSeeder createSeeder(String rawPassword) {
        AppProperties props = new AppProperties();
        props.getDemoSeed().setEnabled(true);
        props.getDemoSeed().setDefaultPassword(rawPassword);
        return new DevDemoDataSeeder(
            props,
            passwordEncoder,
            roleRepository,
            userRepository,
            projectRepository,
            projectMemberRepository,
            repositoryEntityRepository,
            commitRepository,
            pullRequestRepository,
            issueRepository,
            issueHistoryRepository,
            sprintRepository,
            taskRepository,
            taskHistoryRepository,
            qualityGateRepository,
            integrationRepository,
            snapshotRepository,
            codeIssueRepository,
            debtRepository,
            healthSnapshotRepository,
            reportRepository,
            notificationRepository,
            aiCodeReviewRepository,
            securityEventRepository,
            securityAlertRepository,
            activityLogRepository
        );
    }

    @Test
    void nonDevAndProdProfile_ShouldExcludeSeederEvenWhenPropertyEnabled() {
        try (ConfigurableApplicationContext prodCtx = new SpringApplicationBuilder(DevPulseApplication.class)
                .web(WebApplicationType.NONE)
                .run(
                    "--spring.main.banner-mode=off",
                    "--spring.profiles.active=prod,test",
                    "--SPRING_PROFILES_ACTIVE=prod,test",
                    "--spring.datasource.url=jdbc:h2:mem:seed_prod_excl;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DEFAULT_NULL_ORDERING=HIGH",
                    "--DB_URL=jdbc:h2:mem:seed_prod_excl;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DEFAULT_NULL_ORDERING=HIGH",
                    "--spring.datasource.username=sa",
                    "--DB_USERNAME=sa",
                    "--spring.datasource.password=StrongProdTestDb!2026",
                    "--DB_PASSWORD=StrongProdTestDb!2026",
                    "--JWT_SECRET=ZGV2cHVsc2UtdGVzdC1zZWNyZXQta2V5LWZvci1qdW5pdC1zdWl0ZS1vbmx5LTIwMjY=",
                    "--GITHUB_TOKEN_ENCRYPTION_KEY=ZGV2cHVsc2UtdGVzdC1naXRodWItdG9rZW4tZW5jcnlwdGlvbi1rZXktMjAyNg==",
                    "--CORS_ALLOWED_ORIGINS=http://localhost:5173",
                    "--devpulse.demo-seed.enabled=true",
                    "--devpulse.demo-seed.default-password=TestDemoPass!2026"
                )) {
            assertTrue(prodCtx.getBeansOfType(DevDemoDataSeeder.class).isEmpty(),
                "DevDemoDataSeeder bean must NEVER load under prod profile");
            assertEquals(0L, prodCtx.getBean(UserRepository.class).count());
            assertEquals(0L, prodCtx.getBean(ProjectRepository.class).count());
        }

        try (ConfigurableApplicationContext nonDevCtx = new SpringApplicationBuilder(DevPulseApplication.class)
                .web(WebApplicationType.NONE)
                .run(
                    "--spring.main.banner-mode=off",
                    "--spring.profiles.active=test",
                    "--SPRING_PROFILES_ACTIVE=test",
                    "--spring.datasource.url=jdbc:h2:mem:seed_nondev_excl;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DEFAULT_NULL_ORDERING=HIGH",
                    "--devpulse.demo-seed.enabled=true",
                    "--devpulse.demo-seed.default-password=TestDemoPass!2026"
                )) {
            assertTrue(nonDevCtx.getBeansOfType(DevDemoDataSeeder.class).isEmpty(),
                "DevDemoDataSeeder bean must NEVER load under non-dev profile");
            assertEquals(0L, nonDevCtx.getBean(UserRepository.class).count());
            assertEquals(0L, nonDevCtx.getBean(ProjectRepository.class).count());
        }
    }

    @Test
    void disabledProperty_ShouldExcludeSeederUnderDevProfile() {
        try (ConfigurableApplicationContext ctx = new SpringApplicationBuilder(DevPulseApplication.class)
                .web(WebApplicationType.NONE)
                .run(
                    "--spring.main.banner-mode=off",
                    "--spring.profiles.active=dev,test",
                    "--SPRING_PROFILES_ACTIVE=dev,test",
                    "--spring.datasource.url=jdbc:h2:mem:seed_disabled;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DEFAULT_NULL_ORDERING=HIGH",
                    "--devpulse.demo-seed.enabled=false",
                    "--devpulse.demo-seed.default-password=TestDemoPass!2026"
                )) {
            assertTrue(ctx.getBeansOfType(DevDemoDataSeeder.class).isEmpty(),
                "DevDemoDataSeeder bean must NOT load when devpulse.demo-seed.enabled=false");
            assertEquals(0L, ctx.getBean(UserRepository.class).count());
        }
    }

    @Test
    void blankPassword_ShouldSkipSeedingAndCreateNoRecords() {
        try (ConfigurableApplicationContext ctx = new SpringApplicationBuilder(DevPulseApplication.class)
                .web(WebApplicationType.NONE)
                .run(
                    "--spring.main.banner-mode=off",
                    "--spring.profiles.active=dev,test",
                    "--SPRING_PROFILES_ACTIVE=dev,test",
                    "--spring.datasource.url=jdbc:h2:mem:seed_blank_pw;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DEFAULT_NULL_ORDERING=HIGH",
                    "--devpulse.demo-seed.enabled=true",
                    "--devpulse.demo-seed.default-password=   "
                )) {
            assertEquals(1, ctx.getBeansOfType(DevDemoDataSeeder.class).size());
            assertEquals(0L, ctx.getBean(UserRepository.class).count());
            assertEquals(0L, ctx.getBean(ProjectRepository.class).count());
            assertEquals(0L, ctx.getBean(RepositoryEntityRepository.class).count());
        }
    }

    @Test
    @Transactional
    void existingUsersPasswordsProjectsAndTasks_ShouldRemainUnchanged() {
        Role adminRole = roleRepository.findByName(RoleName.ADMIN).orElseThrow();
        Role devRole = roleRepository.findByName(RoleName.DEVELOPER).orElseThrow();

        User preExistingDemoAdmin = new User();
        preExistingDemoAdmin.setUsername("demo.admin");
        preExistingDemoAdmin.setEmail("original.admin@company.local");
        preExistingDemoAdmin.setFullName("Original Custom Admin");
        preExistingDemoAdmin.setPasswordHash(passwordEncoder.encode("PreExistingSecret!99"));
        preExistingDemoAdmin.setActive(true);
        preExistingDemoAdmin.setRoles(new HashSet<>(Set.of(adminRole)));
        preExistingDemoAdmin = userRepository.save(preExistingDemoAdmin);

        User legacyDev = new User();
        legacyDev.setUsername("legacy.user");
        legacyDev.setEmail("legacy.user@company.local");
        legacyDev.setFullName("Legacy Engineer");
        legacyDev.setPasswordHash(passwordEncoder.encode("LegacySecret!88"));
        legacyDev.setActive(true);
        legacyDev.setRoles(new HashSet<>(Set.of(devRole)));
        legacyDev = userRepository.save(legacyDev);

        Project existingProject = new Project();
        existingProject.setProjectKey("FINX");
        existingProject.setName("Pre-Existing FINX Project");
        existingProject.setDescription("Must not be overwritten");
        existingProject.setStatus(ProjectStatus.ACTIVE);
        existingProject.setOwner(preExistingDemoAdmin);
        existingProject = projectRepository.save(existingProject);

        Project unrelatedProject = new Project();
        unrelatedProject.setProjectKey("LEGACY");
        unrelatedProject.setName("Legacy Platform");
        unrelatedProject.setStatus(ProjectStatus.ACTIVE);
        unrelatedProject.setOwner(legacyDev);
        unrelatedProject = projectRepository.save(unrelatedProject);

        Task legacyTask = new Task();
        legacyTask.setProject(unrelatedProject);
        legacyTask.setCreatedBy(legacyDev);
        legacyTask.setAssignee(legacyDev);
        legacyTask.setTitle("Preserve Legacy Production Support Task");
        legacyTask.setStatus(TaskStatus.IN_PROGRESS);
        legacyTask.setPriority(Priority.HIGH);
        legacyTask = taskRepository.save(legacyTask);

        createSeeder("NewDemoPass!2026").seedDemoData();

        User reloadedAdmin = userRepository.findById(preExistingDemoAdmin.getId()).orElseThrow();
        assertEquals("original.admin@company.local", reloadedAdmin.getEmail());
        assertEquals("Original Custom Admin", reloadedAdmin.getFullName());
        assertTrue(passwordEncoder.matches("PreExistingSecret!99", reloadedAdmin.getPasswordHash()));
        assertFalse(passwordEncoder.matches("NewDemoPass!2026", reloadedAdmin.getPasswordHash()));

        Project reloadedFinx = projectRepository.findById(existingProject.getId()).orElseThrow();
        assertEquals("Pre-Existing FINX Project", reloadedFinx.getName());
        assertEquals("Must not be overwritten", reloadedFinx.getDescription());

        assertTrue(projectRepository.findByProjectKeyIgnoreCase("LEGACY").isPresent());
        Task reloadedLegacyTask = taskRepository.findById(legacyTask.getId()).orElseThrow();
        assertEquals("Preserve Legacy Production Support Task", reloadedLegacyTask.getTitle());
    }

    @Test
    @Transactional
    void securityEventsAndAlerts_ShouldRemainIdempotentBeyond30DaysAndAcrossStatuses() {
        Instant oldTimestamp = Instant.now().minus(65, ChronoUnit.DAYS);

        SecurityAlert oldResolvedBruteForce = new SecurityAlert();
        oldResolvedBruteForce.setAlertType("REPEATED_FAILED_LOGINS");
        oldResolvedBruteForce.setSeverity(SecuritySeverity.HIGH);
        oldResolvedBruteForce.setStatus(SecurityAlertStatus.RESOLVED);
        oldResolvedBruteForce.setSourceIp("198.51.100.77");
        oldResolvedBruteForce.setTargetIdentifier("demo.admin");
        oldResolvedBruteForce.setTitle("Old resolved brute-force alert");
        oldResolvedBruteForce.setDescription("Resolved over 60 days ago");
        oldResolvedBruteForce.setAttemptCount(4);
        oldResolvedBruteForce.setDedupKey("DEMO_BRUTE_FORCE:198.51.100.77");
        oldResolvedBruteForce.setDetectedAt(oldTimestamp);
        oldResolvedBruteForce = securityAlertRepository.save(oldResolvedBruteForce);

        SecurityAlert oldAckRateLimit = new SecurityAlert();
        oldAckRateLimit.setAlertType("RATE_LIMIT_TRIGGERED");
        oldAckRateLimit.setSeverity(SecuritySeverity.HIGH);
        oldAckRateLimit.setStatus(SecurityAlertStatus.ACKNOWLEDGED);
        oldAckRateLimit.setSourceIp("203.0.113.42");
        oldAckRateLimit.setTargetIdentifier("demo.dev.alex");
        oldAckRateLimit.setTitle("Old acknowledged rate-limit alert");
        oldAckRateLimit.setDescription("Acknowledged over 60 days ago");
        oldAckRateLimit.setAttemptCount(5);
        oldAckRateLimit.setDedupKey("DEMO_RATE_LIMIT:203.0.113.42");
        oldAckRateLimit.setDetectedAt(oldTimestamp);
        securityAlertRepository.save(oldAckRateLimit);

        securityEventRepository.save(SecurityEvent.create(
            SecurityEventType.LOGIN_SUCCESS, SecuritySeverity.INFO, null, "demo.admin",
            "10.24.1.15", "/api/v1/auth/login", "SUCCESS", "Successful login for @demo.admin",
            null, oldTimestamp
        ));
        securityEventRepository.save(SecurityEvent.create(
            SecurityEventType.LOGIN_SUCCESS, SecuritySeverity.INFO, null, "real.user",
            "10.24.9.9", "/api/v1/auth/login", "SUCCESS", "Existing real production event",
            null, oldTimestamp
        ));

        DevDemoDataSeeder seeder = createSeeder("TestDemoPass!2026");
        seeder.seedDemoData();
        long alertsAfterFirst = securityAlertRepository.count();
        long eventsAfterFirst = securityEventRepository.count();

        seeder.seedDemoData();
        assertEquals(2L, alertsAfterFirst);
        assertEquals(alertsAfterFirst, securityAlertRepository.count());
        assertEquals(eventsAfterFirst, securityEventRepository.count());
        assertEquals(2L, eventsAfterFirst, "Existing >30d RESOLVED/ACKNOWLEDGED alerts must suppress re-seeding old security events");
        assertEquals(SecurityAlertStatus.RESOLVED,
            securityAlertRepository.findById(oldResolvedBruteForce.getId()).orElseThrow().getStatus());
        assertTrue(securityEventRepository.existsByEventTypeAndTargetResourceAndSummary(
            SecurityEventType.LOGIN_SUCCESS, "/api/v1/auth/login", "Existing real production event"
        ));
    }

    @Test
    @Transactional
    void duplicateRepoUrlAcrossProjects_ShouldSkipConflictingRepoWithoutFailingOrOverwriting() {
        Role pmRole = roleRepository.findByName(RoleName.PROJECT_MANAGER).orElseThrow();
        User externalPm = new User();
        externalPm.setUsername("external.pm");
        externalPm.setEmail("external.pm@company.local");
        externalPm.setFullName("External PM");
        externalPm.setPasswordHash(passwordEncoder.encode("ExternalPass!123"));
        externalPm.setActive(true);
        externalPm.setRoles(new HashSet<>(Set.of(pmRole)));
        externalPm = userRepository.save(externalPm);

        Project externalProject = new Project();
        externalProject.setProjectKey("EXT");
        externalProject.setName("External Ownership Project");
        externalProject.setStatus(ProjectStatus.ACTIVE);
        externalProject.setOwner(externalPm);
        externalProject = projectRepository.save(externalProject);

        Repository existingRepo = new Repository();
        existingRepo.setProject(externalProject);
        existingRepo.setName("finedge-ledger-api");
        existingRepo.setFullName("demo-org/finedge-ledger-api");
        existingRepo.setRepoUrl("https://github.com/demo-org/finedge-ledger-api");
        existingRepo.setDefaultBranch("main");
        existingRepo.setSyncStatus(SyncStatus.SYNCED);
        existingRepo = repositoryEntityRepository.save(existingRepo);

        createSeeder("TestDemoPass!2026").seedDemoData();

        List<Repository> matchingUrlRepos = repositoryEntityRepository.findAll().stream()
            .filter(r -> "https://github.com/demo-org/finedge-ledger-api".equalsIgnoreCase(r.getRepoUrl()))
            .toList();
        assertEquals(1, matchingUrlRepos.size(), "Global repo_url uniqueness must prevent duplicate insert under FINX");
        assertEquals(externalProject.getId(), matchingUrlRepos.get(0).getProject().getId());
        assertTrue(projectRepository.findByProjectKeyIgnoreCase("FINX").isPresent());
        assertTrue(repositoryEntityRepository.findByProjectId(
            projectRepository.findByProjectKeyIgnoreCase("FINX").orElseThrow().getId()
        ).stream().anyMatch(r -> "demo-org/finedge-merchant-ui".equalsIgnoreCase(r.getFullName())));
    }
}
