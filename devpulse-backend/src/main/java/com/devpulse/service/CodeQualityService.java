package com.devpulse.service;

import com.devpulse.config.AppProperties;
import com.devpulse.dto.request.CodeIssueAssignRequest;
import com.devpulse.dto.request.CodeIssueStatusUpdateRequest;
import com.devpulse.dto.request.SonarIntegrationConfigRequest;
import com.devpulse.dto.request.StaticAnalysisImportRequest;
import com.devpulse.dto.response.*;
import com.devpulse.entity.*;
import com.devpulse.entity.enums.*;
import com.devpulse.exception.BadRequestException;
import com.devpulse.exception.ResourceNotFoundException;
import com.devpulse.integration.SonarQubeIntegrationClient;
import com.devpulse.integration.SonarQubeSnapshot;
import com.devpulse.integration.StaticAnalysisReportParser;
import com.devpulse.mapper.CodeQualityMapper;
import com.devpulse.repository.*;
import com.devpulse.security.SecurityUtils;
import com.devpulse.security.TokenEncryptionService;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.persistence.criteria.Predicate;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.temporal.WeekFields;
import java.util.*;

@Service
public class CodeQualityService {

    private static final DateTimeFormatter MONTH_FORMAT = DateTimeFormatter.ofPattern("MMM yyyy", Locale.US);
    private static final Set<CodeIssueStatus> OPEN_STATUSES = Set.of(CodeIssueStatus.OPEN, CodeIssueStatus.IN_PROGRESS);
    private static final Set<CodeIssueStatus> RESOLVED_STATUSES = Set.of(
        CodeIssueStatus.RESOLVED, CodeIssueStatus.FALSE_POSITIVE, CodeIssueStatus.ACCEPTED_RISK
    );

    private final AnalysisIntegrationRepository integrationRepository;
    private final CodeQualitySnapshotRepository snapshotRepository;
    private final CodeIssueRepository codeIssueRepository;
    private final TechnicalDebtRecordRepository debtRepository;
    private final RepositoryEntityRepository repositoryEntityRepository;
    private final ProjectService projectService;
    private final UserService userService;
    private final QualityGateService qualityGateService;
    private final CodeQualityScoreCalculator scoreCalculator;
    private final SonarQubeIntegrationClient sonarClient;
    private final StaticAnalysisReportParser staticParser;
    private final TokenEncryptionService tokenEncryptionService;
    private final ActivityLogService activityLogService;
    private final CodeQualityMapper mapper;
    private final AppProperties appProperties;
    private final ObjectMapper objectMapper;
    private final NotificationService notificationService;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private SecurityMonitoringService securityMonitoringService;

    public CodeQualityService(
            AnalysisIntegrationRepository integrationRepository,
            CodeQualitySnapshotRepository snapshotRepository,
            CodeIssueRepository codeIssueRepository,
            TechnicalDebtRecordRepository debtRepository,
            RepositoryEntityRepository repositoryEntityRepository,
            ProjectService projectService,
            UserService userService,
            QualityGateService qualityGateService,
            CodeQualityScoreCalculator scoreCalculator,
            SonarQubeIntegrationClient sonarClient,
            StaticAnalysisReportParser staticParser,
            TokenEncryptionService tokenEncryptionService,
            ActivityLogService activityLogService,
            CodeQualityMapper mapper,
            AppProperties appProperties,
            ObjectMapper objectMapper
    ) {
        this(integrationRepository, snapshotRepository, codeIssueRepository, debtRepository, repositoryEntityRepository,
            projectService, userService, qualityGateService, scoreCalculator, sonarClient, staticParser,
            tokenEncryptionService, activityLogService, mapper, appProperties, objectMapper, null);
    }

    @org.springframework.beans.factory.annotation.Autowired
    public CodeQualityService(
            AnalysisIntegrationRepository integrationRepository,
            CodeQualitySnapshotRepository snapshotRepository,
            CodeIssueRepository codeIssueRepository,
            TechnicalDebtRecordRepository debtRepository,
            RepositoryEntityRepository repositoryEntityRepository,
            ProjectService projectService,
            UserService userService,
            QualityGateService qualityGateService,
            CodeQualityScoreCalculator scoreCalculator,
            SonarQubeIntegrationClient sonarClient,
            StaticAnalysisReportParser staticParser,
            TokenEncryptionService tokenEncryptionService,
            ActivityLogService activityLogService,
            CodeQualityMapper mapper,
            AppProperties appProperties,
            ObjectMapper objectMapper,
            NotificationService notificationService
    ) {
        this.integrationRepository = integrationRepository;
        this.snapshotRepository = snapshotRepository;
        this.codeIssueRepository = codeIssueRepository;
        this.debtRepository = debtRepository;
        this.repositoryEntityRepository = repositoryEntityRepository;
        this.projectService = projectService;
        this.userService = userService;
        this.qualityGateService = qualityGateService;
        this.scoreCalculator = scoreCalculator;
        this.sonarClient = sonarClient;
        this.staticParser = staticParser;
        this.tokenEncryptionService = tokenEncryptionService;
        this.activityLogService = activityLogService;
        this.mapper = mapper;
        this.appProperties = appProperties;
        this.objectMapper = objectMapper;
        this.notificationService = notificationService;
    }

    @Transactional(readOnly = true)
    public AnalysisIntegrationResponse getIntegration(Long projectId) {
        Project project = projectService.findProjectOrThrow(projectId);
        projectService.verifyProjectMemberAccess(project);

        AnalysisIntegration integration = integrationRepository.findByProjectIdAndProvider(projectId, AnalysisProvider.SONARQUBE)
            .or(() -> integrationRepository.findByProjectIdAndProvider(projectId, AnalysisProvider.SONARCLOUD))
            .orElseGet(() -> {
                AnalysisIntegration unconfigured = new AnalysisIntegration();
                unconfigured.setProject(project);
                unconfigured.setProvider(AnalysisProvider.SONARQUBE);
                unconfigured.setLastSyncStatus(AnalysisSyncStatus.UNCONFIGURED);
                return unconfigured;
            });

        return mapper.toIntegrationResponse(
            integration,
            appProperties.getSonarqube().getUrl(),
            StringUtils.hasText(appProperties.getSonarqube().getToken())
        );
    }

    @Transactional
    public AnalysisIntegrationResponse configureIntegration(Long projectId, SonarIntegrationConfigRequest request) {
        if (request.provider() != AnalysisProvider.SONARQUBE && request.provider() != AnalysisProvider.SONARCLOUD) {
            throw new BadRequestException("Integration configuration supports SONARQUBE or SONARCLOUD");
        }
        Project project = projectService.findProjectOrThrow(projectId);
        projectService.verifyProjectManagementAccess(project);
        User actor = userService.findUserOrThrow(SecurityUtils.getCurrentUserId());

        AnalysisIntegration integration = integrationRepository.findByProjectIdAndProvider(projectId, request.provider())
            .or(() -> integrationRepository.findByProjectId(projectId).stream().findFirst())
            .orElseGet(() -> {
                AnalysisIntegration created = new AnalysisIntegration();
                created.setProject(project);
                created.setCreatedBy(actor);
                return created;
            });

        integration.setProvider(request.provider());
        integration.setServerUrl(StringUtils.hasText(request.serverUrl())
            ? request.serverUrl().trim()
            : (request.provider() == AnalysisProvider.SONARCLOUD ? "https://sonarcloud.io" : appProperties.getSonarqube().getUrl()));
        integration.setProjectKey(request.projectKey().trim());
        integration.setOrganization(StringUtils.hasText(request.organization())
            ? request.organization().trim()
            : (StringUtils.hasText(appProperties.getSonarqube().getOrganization()) ? appProperties.getSonarqube().getOrganization() : null));
        integration.setBranchName(StringUtils.hasText(request.branchName()) ? request.branchName().trim() : null);
        integration.setAutoSyncEnabled(request.autoSyncEnabled());
        integration.setEnabled(request.enabled());

        if (request.clearToken()) {
            integration.setEncryptedToken(null);
        } else if (StringUtils.hasText(request.token())) {
            integration.setEncryptedToken(tokenEncryptionService.encrypt(request.token().trim()));
        }

        if (integration.getLastSyncStatus() == AnalysisSyncStatus.UNCONFIGURED) {
            integration.setLastSyncStatus(AnalysisSyncStatus.NEVER_RUN);
        }

        AnalysisIntegration saved = integrationRepository.save(integration);
        activityLogService.record(
            project,
            actor,
            "ANALYSIS_INTEGRATION",
            saved.getId(),
            "SONAR_INTEGRATION_UPDATED",
            "Configured " + saved.getProvider() + " integration for project " + project.getProjectKey(),
            null
        );
        if (securityMonitoringService != null) {
            securityMonitoringService.recordAdminOrConfigEvent(
                com.devpulse.entity.enums.SecurityEventType.CONFIG_CHANGED,
                com.devpulse.entity.enums.SecuritySeverity.MEDIUM,
                actor.getId(),
                actor.getUsername(),
                "integration:" + project.getProjectKey(),
                "Updated " + saved.getProvider() + " integration config for " + project.getProjectKey(),
                "{\"projectId\":" + project.getId() + ",\"provider\":\"" + saved.getProvider()
                    + "\",\"tokenUpdated\":" + StringUtils.hasText(request.token())
                    + ",\"clearToken\":" + request.clearToken() + "}"
            );
        }

        return mapper.toIntegrationResponse(
            saved,
            appProperties.getSonarqube().getUrl(),
            StringUtils.hasText(appProperties.getSonarqube().getToken())
        );
    }

    @Transactional
    public AnalysisIntegrationResponse syncSonarQube(Long projectId) {
        Project project = projectService.findProjectOrThrow(projectId);
        projectService.verifyProjectManagementAccess(project);
        User actor = userService.findUserOrThrow(SecurityUtils.getCurrentUserId());

        AnalysisIntegration integration = integrationRepository.findByProjectId(projectId).stream()
            .filter(i -> i.getProvider() == AnalysisProvider.SONARQUBE || i.getProvider() == AnalysisProvider.SONARCLOUD)
            .findFirst()
            .orElseThrow(() -> new BadRequestException("Configure SonarQube/SonarCloud project mapping before syncing"));

        return executeSonarSync(integration, actor);
    }

    @Transactional
    public void syncSonarQubeScheduled(AnalysisIntegration integration) {
        executeSonarSync(integration, null);
    }

    private AnalysisIntegrationResponse executeSonarSync(AnalysisIntegration integration, User actor) {
        Project project = integration.getProject();
        String plainToken = StringUtils.hasText(integration.getEncryptedToken())
            ? tokenEncryptionService.decrypt(integration.getEncryptedToken())
            : appProperties.getSonarqube().getToken();

        integration.setLastSyncStatus(AnalysisSyncStatus.SYNCING);
        integration.setLastSyncError(null);
        integrationRepository.save(integration);

        try {
            SonarQubeSnapshot remote = sonarClient.fetchProjectAnalysis(
                integration.getServerUrl(),
                integration.getProjectKey(),
                integration.getOrganization(),
                integration.getBranchName(),
                plainToken
            );

            int criticalCount = 0;
            int highCount = 0;
            int mediumCount = 0;
            int lowCount = 0;
            int infoCount = 0;
            for (SonarQubeSnapshot.SonarIssueData issueData : remote.issues()) {
                switch (issueData.severity()) {
                    case CRITICAL -> criticalCount++;
                    case HIGH -> highCount++;
                    case MEDIUM -> mediumCount++;
                    case LOW -> lowCount++;
                    case INFORMATIONAL -> infoCount++;
                }
            }

            List<Repository> projectRepos = repositoryEntityRepository.findByProjectId(project.getId());
            Repository mappedRepo = projectRepos.size() == 1 ? projectRepos.get(0) : null;

            Double qualityScore = scoreCalculator.computeQualityScore(
                criticalCount,
                highCount,
                mediumCount,
                lowCount,
                remote.bugs(),
                remote.vulnerabilities(),
                remote.codeSmells(),
                remote.duplicationPercentage(),
                remote.coveragePercentage()
            );

            CodeQualitySnapshot snapshot = new CodeQualitySnapshot();
            snapshot.setProject(project);
            snapshot.setRepository(mappedRepo);
            snapshot.setSourceTool(integration.getProvider());
            snapshot.setBranchName(remote.branchName());
            snapshot.setAnalysisStatus("COMPLETED");
            snapshot.setQualityScore(qualityScore);
            snapshot.setQualityGateStatus(remote.qualityGateStatus());
            int totalIssues = sumNullable(remote.bugs(), remote.vulnerabilities(), remote.codeSmells());
            snapshot.setTotalIssues(totalIssues);
            snapshot.setBugsCount(remote.bugs());
            snapshot.setVulnerabilitiesCount(remote.vulnerabilities());
            snapshot.setCodeSmellsCount(remote.codeSmells());
            snapshot.setCriticalIssuesCount(criticalCount);
            snapshot.setHighIssuesCount(highCount);
            snapshot.setMediumIssuesCount(mediumCount);
            snapshot.setLowIssuesCount(lowCount);
            snapshot.setInfoIssuesCount(infoCount);
            snapshot.setDuplicationPercentage(remote.duplicationPercentage());
            snapshot.setDuplicatedLines(remote.duplicatedLines());
            snapshot.setLinesOfCode(remote.linesOfCode());
            snapshot.setTestCoveragePercentage(remote.coveragePercentage());
            snapshot.setTechnicalDebtMinutes(remote.technicalDebtMinutes());
            snapshot.setMaintainabilityRating(remote.maintainabilityRating() != null
                ? remote.maintainabilityRating()
                : scoreCalculator.deriveMaintainabilityRating(remote.codeSmells(), remote.technicalDebtMinutes(), remote.linesOfCode()));
            snapshot.setReliabilityRating(remote.reliabilityRating());
            snapshot.setSecurityRating(remote.securityRating());
            snapshot.setAnalyzedAt(remote.analyzedAt());
            snapshot.setMetricSourcesJson(serializeSources(Map.of(
                "bugs", integration.getProvider().name(),
                "vulnerabilities", integration.getProvider().name(),
                "codeSmells", integration.getProvider().name(),
                "coverage", remote.coveragePercentage() != null ? integration.getProvider().name() : "UNAVAILABLE",
                "duplication", remote.duplicationPercentage() != null ? integration.getProvider().name() : "UNAVAILABLE",
                "technicalDebt", remote.technicalDebtMinutes() != null ? integration.getProvider().name() : "UNAVAILABLE"
            )));
            snapshotRepository.save(snapshot);

            for (SonarQubeSnapshot.SonarIssueData item : remote.issues()) {
                upsertCodeIssue(
                    project,
                    mappedRepo,
                    integration.getProvider(),
                    item.externalKey(),
                    item.ruleId(),
                    item.title(),
                    item.description(),
                    item.filePath(),
                    item.lineNumber(),
                    item.language(),
                    item.category(),
                    item.severity(),
                    item.remediationMinutes(),
                    item.effortEstimated(),
                    item.firstDetectedAt(),
                    item.lastDetectedAt()
                );
            }

            Instant now = Instant.now();
            integration.setLastSyncStatus(AnalysisSyncStatus.SYNCED);
            integration.setLastSyncError(null);
            integration.setLastSyncedAt(now);
            integration.setLastSuccessfulAnalysisAt(remote.analyzedAt() != null ? remote.analyzedAt() : now);
            AnalysisIntegration saved = integrationRepository.save(integration);

            QualityGateStatusResponse evaluatedGate = qualityGateService.evaluateProjectGateInternal(project);
            if (notificationService != null && evaluatedGate.status() == QualityGateStatus.FAILED) {
                notificationService.notifyQualityGateFailed(project, evaluatedGate);
            }

            activityLogService.record(
                project,
                actor,
                "ANALYSIS_INTEGRATION",
                saved.getId(),
                "SONAR_SYNC_COMPLETED",
                "Synchronized " + saved.getProvider() + " metrics for project " + project.getProjectKey(),
                null
            );

            return mapper.toIntegrationResponse(
                saved,
                appProperties.getSonarqube().getUrl(),
                StringUtils.hasText(appProperties.getSonarqube().getToken())
            );
        } catch (RuntimeException ex) {
            integration.setLastSyncStatus(AnalysisSyncStatus.FAILED);
            integration.setLastSyncError(sanitizeError(ex.getMessage()));
            integration.setLastSyncedAt(Instant.now());
            integrationRepository.save(integration);

            activityLogService.record(
                project,
                actor,
                "ANALYSIS_INTEGRATION",
                integration.getId(),
                "SONAR_SYNC_FAILED",
                "SonarQube sync failed for project " + project.getProjectKey() + ": " + sanitizeError(ex.getMessage()),
                null
            );
            throw ex;
        }
    }

    @Transactional
    public CodeQualityDashboardResponse.SnapshotSummaryItem importStaticAnalysis(StaticAnalysisImportRequest request) {
        Project project = projectService.findProjectOrThrow(request.projectId());
        projectService.verifyProjectManagementAccess(project);
        User actor = userService.findUserOrThrow(SecurityUtils.getCurrentUserId());

        Repository repo = null;
        if (request.repositoryId() != null) {
            repo = repositoryEntityRepository.findById(request.repositoryId())
                .orElseThrow(() -> new ResourceNotFoundException("Repository not found with id: " + request.repositoryId()));
            if (!repo.getProject().getId().equals(project.getId())) {
                throw new BadRequestException("Repository does not belong to project " + project.getProjectKey());
            }
        }

        StaticAnalysisReportParser.ParsedReport parsed = staticParser.parse(
            request.tool(),
            request.reportContent(),
            request.linesOfCode(),
            request.language()
        );

        Instant now = Instant.now();
        for (StaticAnalysisReportParser.ParsedIssue issue : parsed.issues()) {
            upsertCodeIssue(
                project,
                repo,
                parsed.tool(),
                issue.externalIssueKey(),
                issue.ruleId(),
                issue.title(),
                issue.description(),
                issue.filePath(),
                issue.lineNumber(),
                issue.language(),
                issue.category(),
                issue.severity(),
                null,
                false,
                now,
                now
            );
        }

        Double qualityScore = scoreCalculator.computeQualityScore(
            parsed.criticalCount(),
            parsed.highCount(),
            parsed.mediumCount(),
            parsed.lowCount(),
            parsed.bugsCount(),
            parsed.vulnerabilitiesCount(),
            parsed.codeSmellsCount(),
            parsed.duplicationPercentage(),
            null
        );

        CodeQualitySnapshot snapshot = new CodeQualitySnapshot();
        snapshot.setProject(project);
        snapshot.setRepository(repo);
        snapshot.setSourceTool(parsed.tool());
        snapshot.setProgrammingLanguage(parsed.language());
        snapshot.setBranchName(StringUtils.hasText(request.branchName())
            ? request.branchName().trim()
            : (repo != null ? repo.getDefaultBranch() : null));
        snapshot.setAnalysisStatus("COMPLETED");
        snapshot.setQualityScore(qualityScore);
        snapshot.setTotalIssues(parsed.totalIssues());
        snapshot.setBugsCount(parsed.bugsCount());
        snapshot.setVulnerabilitiesCount(parsed.vulnerabilitiesCount());
        snapshot.setCodeSmellsCount(parsed.codeSmellsCount());
        snapshot.setCriticalIssuesCount(parsed.criticalCount());
        snapshot.setHighIssuesCount(parsed.highCount());
        snapshot.setMediumIssuesCount(parsed.mediumCount());
        snapshot.setLowIssuesCount(parsed.lowCount());
        snapshot.setInfoIssuesCount(parsed.infoCount());
        snapshot.setDuplicationPercentage(parsed.duplicationPercentage());
        snapshot.setDuplicatedLines(parsed.duplicatedLines());
        snapshot.setLinesOfCode(parsed.linesOfCode());
        snapshot.setMaintainabilityRating(scoreCalculator.deriveMaintainabilityRating(parsed.codeSmellsCount(), null, parsed.linesOfCode()));
        snapshot.setAnalyzedAt(now);
        snapshot.setMetricSourcesJson(serializeSources(Map.of(
            "issues", parsed.tool().name(),
            "duplication", parsed.duplicationPercentage() != null ? parsed.tool().name() : "UNAVAILABLE",
            "coverage", "UNAVAILABLE",
            "technicalDebt", "UNAVAILABLE"
        )));

        CodeQualitySnapshot savedSnapshot = snapshotRepository.save(snapshot);

        // Re-evaluate project quality gate against the persisted snapshot and issues
        QualityGateStatusResponse evaluatedGate = qualityGateService.evaluateProjectGateInternal(project);
        savedSnapshot.setQualityGateStatus(evaluatedGate.status());
        snapshotRepository.save(savedSnapshot);
        if (notificationService != null && evaluatedGate.status() == QualityGateStatus.FAILED) {
            notificationService.notifyQualityGateFailed(project, evaluatedGate);
        }

        activityLogService.record(
            project,
            actor,
            "CODE_QUALITY",
            savedSnapshot.getId(),
            "STATIC_ANALYSIS_IMPORTED",
            "Imported " + parsed.tool() + " analysis report (" + parsed.totalIssues() + " issues)",
            null
        );

        return toSnapshotSummary(savedSnapshot);
    }

    @Transactional(readOnly = true)
    public CodeQualityDashboardResponse getQualityDashboard(
            Long projectId,
            Long repositoryId,
            String language,
            CodeIssueSeverity severity,
            LocalDate startDate,
            LocalDate endDate,
            String period
    ) {
        List<Long> allowedProjectIds = resolveScopedProjects(projectId, repositoryId);
        if (allowedProjectIds != null && allowedProjectIds.isEmpty()) {
            return emptyDashboard();
        }

        Instant startInstant = startDate != null ? startDate.atStartOfDay().toInstant(ZoneOffset.UTC) : null;
        Instant endInstant = endDate != null ? endDate.plusDays(1).atStartOfDay().toInstant(ZoneOffset.UTC) : null;

        List<CodeQualitySnapshot> allSnapshots = allowedProjectIds == null
            ? snapshotRepository.findAllByOrderByAnalyzedAtAsc()
            : snapshotRepository.findByProjectIdInOrderByAnalyzedAtAsc(allowedProjectIds);
        List<CodeQualitySnapshot> filteredSnapshots = allSnapshots.stream()
            .filter(s -> projectId == null || projectId.equals(s.getProject().getId()))
            .filter(s -> repositoryId == null || (s.getRepository() != null && repositoryId.equals(s.getRepository().getId())))
            .filter(s -> !StringUtils.hasText(language) || language.equalsIgnoreCase(s.getProgrammingLanguage()))
            .filter(s -> startInstant == null || !s.getAnalyzedAt().isBefore(startInstant))
            .filter(s -> endInstant == null || s.getAnalyzedAt().isBefore(endInstant))
            .toList();

        List<CodeIssue> allIssues = allowedProjectIds == null
            ? codeIssueRepository.findAll((Specification<CodeIssue>) null)
            : codeIssueRepository.findByProjectIdIn(allowedProjectIds);
        List<CodeIssue> filteredIssues = allIssues.stream()
            .filter(i -> projectId == null || projectId.equals(i.getProject().getId()))
            .filter(i -> repositoryId == null || (i.getRepository() != null && repositoryId.equals(i.getRepository().getId())))
            .filter(i -> !StringUtils.hasText(language) || language.equalsIgnoreCase(i.getProgrammingLanguage()))
            .filter(i -> severity == null || i.getSeverity() == severity)
            .filter(i -> startInstant == null || !i.getLastDetectedAt().isBefore(startInstant))
            .filter(i -> endInstant == null || i.getLastDetectedAt().isBefore(endInstant))
            .toList();

        Set<String> availableLanguages = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        allSnapshots.forEach(s -> {
            if (StringUtils.hasText(s.getProgrammingLanguage())) availableLanguages.add(s.getProgrammingLanguage());
        });
        allIssues.forEach(i -> {
            if (StringUtils.hasText(i.getProgrammingLanguage())) availableLanguages.add(i.getProgrammingLanguage());
        });

        boolean hasAnalysisData = !filteredSnapshots.isEmpty() || !filteredIssues.isEmpty();
        if (!hasAnalysisData) {
            return new CodeQualityDashboardResponse(
                false, null, null, null, null, null, null, null,
                null, null, null, null, false, null,
                QualityGateStatus.NOT_EVALUATED, null, "No analysis reports imported or synced yet",
                Map.of(), new ArrayList<>(availableLanguages),
                List.of(), List.of(), List.of(), List.of(), List.of()
            );
        }

        // Latest snapshot per (project, repository, sourceTool) avoids double-counting repeated snapshots
        Map<String, CodeQualitySnapshot> latestPerScope = new LinkedHashMap<>();
        for (CodeQualitySnapshot s : filteredSnapshots) {
            String key = s.getProject().getId() + ":" + (s.getRepository() != null ? s.getRepository().getId() : "proj") + ":" + s.getSourceTool();
            latestPerScope.put(key, s);
        }

        List<CodeQualitySnapshot> latestList = new ArrayList<>(latestPerScope.values());
        CodeQualitySnapshot newest = filteredSnapshots.isEmpty() ? null : filteredSnapshots.get(filteredSnapshots.size() - 1);

        int openTotal = (int) filteredIssues.stream().filter(i -> OPEN_STATUSES.contains(i.getStatus())).count();
        int openBugs = (int) filteredIssues.stream()
            .filter(i -> OPEN_STATUSES.contains(i.getStatus()) && i.getCategory() == CodeIssueCategory.BUG)
            .count();
        int openVulns = (int) filteredIssues.stream()
            .filter(i -> OPEN_STATUSES.contains(i.getStatus())
                && (i.getCategory() == CodeIssueCategory.VULNERABILITY
                    || i.getCategory() == CodeIssueCategory.DEPENDENCY
                    || i.getCategory() == CodeIssueCategory.SECURITY_HOTSPOT))
            .count();
        int openSmells = (int) filteredIssues.stream()
            .filter(i -> OPEN_STATUSES.contains(i.getStatus())
                && (i.getCategory() == CodeIssueCategory.CODE_SMELL
                    || i.getCategory() == CodeIssueCategory.STYLE
                    || i.getCategory() == CodeIssueCategory.DUPLICATION))
            .count();

        if (filteredIssues.isEmpty() && newest != null) {
            openTotal = newest.getTotalIssues() != null ? newest.getTotalIssues() : 0;
            openBugs = newest.getBugsCount() != null ? newest.getBugsCount() : 0;
            openVulns = newest.getVulnerabilitiesCount() != null ? newest.getVulnerabilitiesCount() : 0;
            openSmells = newest.getCodeSmellsCount() != null ? newest.getCodeSmellsCount() : 0;
        }

        Double overallScore = averageDouble(latestList.stream().map(CodeQualitySnapshot::getQualityScore).filter(Objects::nonNull).toList());
        Double duplicationPct = averageDouble(latestList.stream().map(CodeQualitySnapshot::getDuplicationPercentage).filter(Objects::nonNull).toList());
        Integer duplicatedLines = sumNonNullInts(latestList.stream().map(CodeQualitySnapshot::getDuplicatedLines).toList());
        Double coveragePct = averageDouble(latestList.stream().map(CodeQualitySnapshot::getTestCoveragePercentage).filter(Objects::nonNull).toList());
        Integer techDebtMins = sumNonNullInts(latestList.stream().map(CodeQualitySnapshot::getTechnicalDebtMinutes).toList());

        List<TechnicalDebtRecord> debtRecords = allowedProjectIds == null
            ? debtRepository.findAll((Specification<TechnicalDebtRecord>) null)
            : debtRepository.findByProjectIdIn(allowedProjectIds);
        if (techDebtMins == null && !debtRecords.isEmpty()) {
            techDebtMins = debtRecords.stream()
                .filter(d -> repositoryId == null || (d.getRepository() != null && repositoryId.equals(d.getRepository().getId())))
                .filter(d -> d.getRemediationStatus() != TechnicalDebtStatus.RESOLVED && d.getRemediationStatus() != TechnicalDebtStatus.WONT_FIX)
                .map(TechnicalDebtRecord::getRemainingMinutes)
                .filter(Objects::nonNull)
                .reduce(0, Integer::sum);
        }

        QualityGateStatus overallGate = QualityGateStatus.NOT_EVALUATED;
        if (projectId != null) {
            Project singleProject = projectService.findProjectOrThrow(projectId);
            overallGate = qualityGateService.evaluateProjectGateInternal(singleProject).status();
        } else if (!latestList.isEmpty()) {
            boolean anyFailed = latestList.stream().anyMatch(s -> s.getQualityGateStatus() == QualityGateStatus.FAILED);
            boolean anyPassed = latestList.stream().anyMatch(s -> s.getQualityGateStatus() == QualityGateStatus.PASSED);
            overallGate = anyFailed ? QualityGateStatus.FAILED : (anyPassed ? QualityGateStatus.PASSED : QualityGateStatus.NOT_EVALUATED);
        }

        Map<String, String> sources = new LinkedHashMap<>();
        String toolSummary = latestList.stream()
            .map(s -> s.getSourceTool().name())
            .distinct()
            .reduce((a, b) -> a + ", " + b)
            .orElse("CODE_ISSUES");
        sources.put("tools", toolSummary);
        sources.put("coverage", coveragePct != null ? toolSummary : "UNAVAILABLE");
        sources.put("duplication", duplicationPct != null ? toolSummary : "UNAVAILABLE");
        sources.put("technicalDebt", techDebtMins != null ? toolSummary : "UNAVAILABLE");

        // Repository comparison built from latest snapshots + open issues per repository
        Map<Long, CodeQualitySnapshot> latestByRepo = new LinkedHashMap<>();
        for (CodeQualitySnapshot s : filteredSnapshots) {
            if (s.getRepository() != null) {
                latestByRepo.put(s.getRepository().getId(), s);
            }
        }
        List<CodeQualityDashboardResponse.RepositoryComparisonItem> repoComparison = latestByRepo.values().stream()
            .map(s -> new CodeQualityDashboardResponse.RepositoryComparisonItem(
                s.getRepository().getId(),
                s.getRepository().getFullName(),
                s.getProject().getName(),
                StringUtils.hasText(s.getProgrammingLanguage()) ? s.getProgrammingLanguage() : s.getRepository().getPrimaryLanguage(),
                s.getQualityScore(),
                s.getQualityGateStatus(),
                s.getTotalIssues() != null ? s.getTotalIssues() : 0,
                s.getBugsCount() != null ? s.getBugsCount() : 0,
                s.getVulnerabilitiesCount() != null ? s.getVulnerabilitiesCount() : 0,
                s.getCodeSmellsCount() != null ? s.getCodeSmellsCount() : 0,
                s.getDuplicationPercentage(),
                s.getTestCoveragePercentage(),
                s.getTechnicalDebtMinutes(),
                s.getMaintainabilityRating(),
                s.getSourceTool().name(),
                s.getAnalyzedAt()
            ))
            .toList();

        boolean monthly = "MONTHLY".equalsIgnoreCase(period);
        Map<String, TrendBucket> buckets = new LinkedHashMap<>();
        for (CodeQualitySnapshot s : filteredSnapshots) {
            String label = bucketLabel(s.getAnalyzedAt(), monthly);
            TrendBucket b = buckets.computeIfAbsent(label, TrendBucket::new);
            if (s.getQualityScore() != null) b.scores.add(s.getQualityScore());
            if (s.getBugsCount() != null) b.bugs += s.getBugsCount();
            if (s.getVulnerabilitiesCount() != null) b.vulns += s.getVulnerabilitiesCount();
            if (s.getCodeSmellsCount() != null) b.smells += s.getCodeSmellsCount();
            if (s.getTechnicalDebtMinutes() != null) {
                b.debtMinutes = (b.debtMinutes != null ? b.debtMinutes : 0) + s.getTechnicalDebtMinutes();
            }
            if (s.getDuplicationPercentage() != null) b.dups.add(s.getDuplicationPercentage());
            b.count++;
        }

        List<CodeQualityDashboardResponse.QualityTrendPoint> trendSeries = buckets.values().stream()
            .map(b -> new CodeQualityDashboardResponse.QualityTrendPoint(
                b.period,
                averageDouble(b.scores),
                b.bugs,
                b.vulns,
                b.smells,
                b.debtMinutes,
                averageDouble(b.dups),
                b.count
            ))
            .toList();

        List<CodeQualityDashboardResponse.SeverityDistributionItem> severityDist = Arrays.stream(CodeIssueSeverity.values())
            .map(sev -> new CodeQualityDashboardResponse.SeverityDistributionItem(
                sev.name(),
                filteredIssues.stream().filter(i -> i.getSeverity() == sev).count()
            ))
            .toList();

        long resolvedCount = filteredIssues.stream().filter(i -> RESOLVED_STATUSES.contains(i.getStatus())).count();
        long unresolvedCount = filteredIssues.stream().filter(i -> OPEN_STATUSES.contains(i.getStatus())).count();
        List<CodeQualityDashboardResponse.ResolvedComparisonItem> resolvedVsUnresolved = List.of(
            new CodeQualityDashboardResponse.ResolvedComparisonItem("UNRESOLVED", unresolvedCount),
            new CodeQualityDashboardResponse.ResolvedComparisonItem("RESOLVED", resolvedCount)
        );

        List<CodeQualitySnapshot> recent = new ArrayList<>(filteredSnapshots);
        Collections.reverse(recent);
        if (recent.size() > 10) {
            recent = recent.subList(0, 10);
        }

        return new CodeQualityDashboardResponse(
            true,
            overallScore,
            openTotal,
            openBugs,
            openVulns,
            openSmells,
            duplicationPct,
            duplicatedLines,
            newest != null ? newest.getMaintainabilityRating() : null,
            newest != null ? newest.getReliabilityRating() : null,
            newest != null ? newest.getSecurityRating() : null,
            techDebtMins,
            false,
            coveragePct,
            overallGate,
            newest != null ? newest.getAnalyzedAt() : null,
            toolSummary,
            sources,
            new ArrayList<>(availableLanguages),
            repoComparison,
            trendSeries,
            severityDist,
            resolvedVsUnresolved,
            recent.stream().map(this::toSnapshotSummary).toList()
        );
    }

    @Transactional(readOnly = true)
    public PagedResponse<CodeIssueResponse> getCodeIssues(
            Long projectId,
            Long repositoryId,
            CodeIssueSeverity severity,
            CodeIssueCategory category,
            CodeIssueStatus status,
            String language,
            AnalysisProvider detectionSource,
            Long assigneeId,
            String search,
            Pageable pageable
    ) {
        List<Long> allowedProjectIds = resolveScopedProjects(projectId, repositoryId);
        if (allowedProjectIds != null && allowedProjectIds.isEmpty()) {
            return PagedResponse.from(Page.empty(pageable), mapper::toCodeIssueResponse);
        }
        Specification<CodeIssue> spec = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (allowedProjectIds != null) {
                predicates.add(root.get("project").get("id").in(allowedProjectIds));
            }
            if (projectId != null) predicates.add(cb.equal(root.get("project").get("id"), projectId));
            if (repositoryId != null) predicates.add(cb.equal(root.get("repository").get("id"), repositoryId));
            if (severity != null) predicates.add(cb.equal(root.get("severity"), severity));
            if (category != null) predicates.add(cb.equal(root.get("category"), category));
            if (status != null) predicates.add(cb.equal(root.get("status"), status));
            if (detectionSource != null) predicates.add(cb.equal(root.get("detectionSource"), detectionSource));
            if (assigneeId != null) predicates.add(cb.equal(root.get("assignee").get("id"), assigneeId));
            if (StringUtils.hasText(language)) {
                predicates.add(cb.equal(cb.lower(root.get("programmingLanguage")), language.trim().toLowerCase(Locale.ROOT)));
            }
            if (StringUtils.hasText(search)) {
                String pattern = "%" + search.trim().toLowerCase(Locale.ROOT) + "%";
                predicates.add(cb.or(
                    cb.like(cb.lower(root.get("title")), pattern),
                    cb.like(cb.lower(root.get("filePath")), pattern),
                    cb.like(cb.lower(root.get("ruleId")), pattern)
                ));
            }
            return cb.and(predicates.toArray(Predicate[]::new));
        };

        Page<CodeIssue> page = codeIssueRepository.findAll(spec, pageable);
        return PagedResponse.from(page, mapper::toCodeIssueResponse);
    }

    @Transactional(readOnly = true)
    public CodeIssueDetailResponse getCodeIssueDetails(Long id) {
        CodeIssue issue = codeIssueRepository.findWithDetailsById(id)
            .orElseThrow(() -> new ResourceNotFoundException("Code issue not found with id: " + id));
        projectService.verifyProjectMemberAccess(issue.getProject());
        return new CodeIssueDetailResponse(
            mapper.toCodeIssueResponse(issue),
            activityLogService.getEntityHistory("CODE_ISSUE", issue.getId())
        );
    }

    @Transactional
    public CodeIssueResponse assignCodeIssue(Long id, CodeIssueAssignRequest request) {
        CodeIssue issue = codeIssueRepository.findWithDetailsById(id)
            .orElseThrow(() -> new ResourceNotFoundException("Code issue not found with id: " + id));
        projectService.verifyProjectContributorAccess(issue.getProject());
        User actor = userService.findUserOrThrow(SecurityUtils.getCurrentUserId());

        User assignee = null;
        if (request != null && request.assigneeId() != null) {
            assignee = userService.findUserOrThrow(request.assigneeId());
            if (!assignee.isActive()) {
                throw new BadRequestException("Cannot assign code issue to an inactive user");
            }
        }
        issue.setAssignee(assignee);
        CodeIssue saved = codeIssueRepository.save(issue);

        activityLogService.record(
            issue.getProject(),
            actor,
            "CODE_ISSUE",
            saved.getId(),
            "CODE_ISSUE_ASSIGNED",
            assignee != null
                ? "Assigned code issue '" + saved.getTitle() + "' to " + assignee.getUsername()
                : "Unassigned code issue '" + saved.getTitle() + "'",
            null
        );
        return mapper.toCodeIssueResponse(saved);
    }

    @Transactional
    public CodeIssueResponse updateCodeIssueStatus(Long id, CodeIssueStatusUpdateRequest request) {
        CodeIssue issue = codeIssueRepository.findWithDetailsById(id)
            .orElseThrow(() -> new ResourceNotFoundException("Code issue not found with id: " + id));
        projectService.verifyProjectContributorAccess(issue.getProject());
        User actor = userService.findUserOrThrow(SecurityUtils.getCurrentUserId());

        CodeIssueStatus prev = issue.getStatus();
        issue.setStatus(request.status());
        if (request.resolutionNotes() != null) {
            issue.setResolutionNotes(request.resolutionNotes().trim());
        }
        if (RESOLVED_STATUSES.contains(request.status())) {
            issue.setResolvedBy(actor);
            if (issue.getResolvedAt() == null) {
                issue.setResolvedAt(Instant.now());
            }
        } else {
            issue.setResolvedBy(null);
            issue.setResolvedAt(null);
        }

        CodeIssue saved = codeIssueRepository.save(issue);

        debtRepository.findByCodeIssueId(saved.getId()).ifPresent(debt -> {
            if (request.status() == CodeIssueStatus.RESOLVED) {
                debt.setRemediationStatus(TechnicalDebtStatus.RESOLVED);
                debt.setRemainingMinutes(0);
                debt.setResolvedAt(Instant.now());
            } else if (request.status() == CodeIssueStatus.FALSE_POSITIVE) {
                debt.setRemediationStatus(TechnicalDebtStatus.WONT_FIX);
                debt.setRemainingMinutes(0);
                debt.setResolvedAt(Instant.now());
            } else if (request.status() == CodeIssueStatus.ACCEPTED_RISK) {
                debt.setRemediationStatus(TechnicalDebtStatus.DEFERRED);
            } else if (request.status() == CodeIssueStatus.IN_PROGRESS) {
                debt.setRemediationStatus(TechnicalDebtStatus.IN_PROGRESS);
                debt.setResolvedAt(null);
            } else {
                debt.setRemediationStatus(TechnicalDebtStatus.OPEN);
                debt.setResolvedAt(null);
            }
            debtRepository.save(debt);
        });

        activityLogService.record(
            issue.getProject(),
            actor,
            "CODE_ISSUE",
            saved.getId(),
            "CODE_ISSUE_STATUS_UPDATED",
            "Changed code issue status from " + prev + " to " + saved.getStatus(),
            null
        );
        return mapper.toCodeIssueResponse(saved);
    }

    private void upsertCodeIssue(
            Project project,
            Repository repo,
            AnalysisProvider source,
            String externalKey,
            String ruleId,
            String title,
            String description,
            String filePath,
            Integer lineNumber,
            String language,
            CodeIssueCategory category,
            CodeIssueSeverity severity,
            Integer remediationMinutes,
            boolean effortEstimated,
            Instant firstDetectedAt,
            Instant lastDetectedAt
    ) {
        CodeIssue entity = codeIssueRepository.findByProjectIdAndDetectionSourceAndExternalIssueKey(
            project.getId(), source, externalKey
        ).orElseGet(() -> {
            CodeIssue created = new CodeIssue();
            created.setProject(project);
            created.setDetectionSource(source);
            created.setExternalIssueKey(externalKey);
            created.setFirstDetectedAt(firstDetectedAt);
            created.setStatus(CodeIssueStatus.OPEN);
            return created;
        });

        entity.setRepository(repo);
        entity.setRuleId(ruleId);
        entity.setTitle(title);
        entity.setDescription(description);
        entity.setFilePath(filePath);
        entity.setLineNumber(lineNumber);
        entity.setProgrammingLanguage(language);
        entity.setCategory(category);
        entity.setSeverity(severity);
        entity.setRemediationMinutes(remediationMinutes);
        entity.setEffortEstimated(effortEstimated);
        entity.setLastDetectedAt(lastDetectedAt);

        CodeIssue saved = codeIssueRepository.save(entity);

        if (remediationMinutes != null && remediationMinutes > 0) {
            TechnicalDebtRecord debt = debtRepository.findByCodeIssueId(saved.getId()).orElseGet(() -> {
                TechnicalDebtRecord r = new TechnicalDebtRecord();
                r.setProject(project);
                r.setCodeIssue(saved);
                r.setSourceTool(source);
                return r;
            });
            debt.setRepository(repo);
            debt.setTitle(title);
            debt.setDescription(description);
            debt.setProgrammingLanguage(language);
            debt.setSeverity(severity);
            debt.setCategory(category.name());
            debt.setEstimatedMinutes(remediationMinutes);
            debt.setEstimated(effortEstimated);
            if (debt.getRemediationStatus() != TechnicalDebtStatus.RESOLVED
                    && debt.getRemediationStatus() != TechnicalDebtStatus.WONT_FIX) {
                debt.setRemainingMinutes(remediationMinutes);
            }
            debtRepository.save(debt);
        }
    }

    private List<Long> resolveScopedProjects(Long projectId, Long repositoryId) {
        if (projectId != null) {
            Project project = projectService.findProjectOrThrow(projectId);
            projectService.verifyProjectMemberAccess(project);
            if (repositoryId != null) {
                Repository repo = repositoryEntityRepository.findById(repositoryId)
                    .orElseThrow(() -> new ResourceNotFoundException("Repository not found with id: " + repositoryId));
                if (!repo.getProject().getId().equals(projectId)) {
                    throw new BadRequestException("Repository does not belong to selected project");
                }
            }
            return List.of(projectId);
        }
        if (repositoryId != null) {
            Repository repo = repositoryEntityRepository.findById(repositoryId)
                .orElseThrow(() -> new ResourceNotFoundException("Repository not found with id: " + repositoryId));
            projectService.verifyProjectMemberAccess(repo.getProject());
            return List.of(repo.getProject().getId());
        }
        return projectService.getAccessibleProjectIdsForCurrentUser();
    }

    private CodeQualityDashboardResponse.SnapshotSummaryItem toSnapshotSummary(CodeQualitySnapshot s) {
        return new CodeQualityDashboardResponse.SnapshotSummaryItem(
            s.getId(),
            s.getProject().getId(),
            s.getProject().getName(),
            s.getRepository() != null ? s.getRepository().getId() : null,
            s.getRepository() != null ? s.getRepository().getFullName() : null,
            s.getSourceTool().name(),
            s.getProgrammingLanguage(),
            s.getAnalysisStatus(),
            s.getQualityScore(),
            s.getQualityGateStatus(),
            s.getTotalIssues(),
            s.getTechnicalDebtMinutes(),
            s.getTestCoveragePercentage(),
            s.getAnalyzedAt()
        );
    }

    private CodeQualityDashboardResponse emptyDashboard() {
        return new CodeQualityDashboardResponse(
            false, null, null, null, null, null, null, null,
            null, null, null, null, false, null,
            QualityGateStatus.NOT_EVALUATED, null, "No analysis data available",
            Map.of(), List.of(), List.of(), List.of(), List.of(), List.of(), List.of()
        );
    }

    private int sumNullable(Integer... values) {
        int sum = 0;
        for (Integer v : values) {
            if (v != null) sum += v;
        }
        return sum;
    }

    private Integer sumNonNullInts(List<Integer> values) {
        int sum = 0;
        boolean any = false;
        for (Integer v : values) {
            if (v != null) {
                sum += v;
                any = true;
            }
        }
        return any ? sum : null;
    }

    private Double averageDouble(List<Double> values) {
        if (values == null || values.isEmpty()) return null;
        double avg = values.stream().mapToDouble(Double::doubleValue).average().orElse(0.0);
        return Math.round(avg * 100.0) / 100.0;
    }

    private String bucketLabel(Instant instant, boolean monthly) {
        var zdt = instant.atZone(ZoneOffset.UTC);
        if (monthly) {
            return MONTH_FORMAT.format(zdt);
        }
        int week = zdt.get(WeekFields.ISO.weekOfWeekBasedYear());
        int year = zdt.get(WeekFields.ISO.weekBasedYear());
        return String.format("%d-W%02d", year, week);
    }

    private String serializeSources(Map<String, String> sources) {
        try {
            return objectMapper.writeValueAsString(sources);
        } catch (JsonProcessingException ex) {
            return "{}";
        }
    }

    private String sanitizeError(String msg) {
        if (!StringUtils.hasText(msg)) return "Unknown SonarQube error";
        String cleaned = msg.replaceAll("(?i)(bearer\\s+)[a-z0-9._-]+", "$1[REDACTED]");
        return cleaned.length() > 900 ? cleaned.substring(0, 900) : cleaned;
    }

    private static class TrendBucket {
        final String period;
        final List<Double> scores = new ArrayList<>();
        final List<Double> dups = new ArrayList<>();
        int bugs;
        int vulns;
        int smells;
        Integer debtMinutes;
        int count;

        TrendBucket(String period) {
            this.period = period;
        }
    }
}
