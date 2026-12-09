package com.devpulse.service;

import com.devpulse.dto.request.QualityGateConfigRequest;
import com.devpulse.dto.response.QualityGateStatusResponse;
import com.devpulse.entity.*;
import com.devpulse.entity.enums.CodeIssueSeverity;
import com.devpulse.entity.enums.CodeIssueStatus;
import com.devpulse.entity.enums.QualityGateStatus;
import com.devpulse.entity.enums.SecurityEventType;
import com.devpulse.entity.enums.SecuritySeverity;
import com.devpulse.repository.CodeIssueRepository;
import com.devpulse.repository.CodeQualitySnapshotRepository;
import com.devpulse.repository.QualityGateConfigurationRepository;
import com.devpulse.security.SecurityUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

@Service
public class QualityGateService {

    private static final Set<CodeIssueStatus> OPEN_STATUSES = Set.of(CodeIssueStatus.OPEN, CodeIssueStatus.IN_PROGRESS);

    private final QualityGateConfigurationRepository qualityGateRepository;
    private final CodeQualitySnapshotRepository snapshotRepository;
    private final CodeIssueRepository codeIssueRepository;
    private final ProjectService projectService;
    private final UserService userService;
    private final ActivityLogService activityLogService;
    private final NotificationService notificationService;

    @Autowired(required = false)
    private SecurityMonitoringService securityMonitoringService;

    public QualityGateService(
            QualityGateConfigurationRepository qualityGateRepository,
            CodeQualitySnapshotRepository snapshotRepository,
            CodeIssueRepository codeIssueRepository,
            ProjectService projectService,
            UserService userService,
            ActivityLogService activityLogService
    ) {
        this(qualityGateRepository, snapshotRepository, codeIssueRepository, projectService, userService, activityLogService, null);
    }

    @Autowired
    public QualityGateService(
            QualityGateConfigurationRepository qualityGateRepository,
            CodeQualitySnapshotRepository snapshotRepository,
            CodeIssueRepository codeIssueRepository,
            ProjectService projectService,
            UserService userService,
            ActivityLogService activityLogService,
            NotificationService notificationService
    ) {
        this.qualityGateRepository = qualityGateRepository;
        this.snapshotRepository = snapshotRepository;
        this.codeIssueRepository = codeIssueRepository;
        this.projectService = projectService;
        this.userService = userService;
        this.activityLogService = activityLogService;
        this.notificationService = notificationService;
    }

    @Transactional(readOnly = true)
    public QualityGateStatusResponse getQualityGateStatus(Long projectId) {
        Project project = projectService.findProjectOrThrow(projectId);
        projectService.verifyProjectMemberAccess(project);
        QualityGateStatusResponse evaluated = evaluateProjectGateInternal(project);
        if (notificationService != null && evaluated.status() == QualityGateStatus.FAILED) {
            notificationService.notifyQualityGateFailed(project, evaluated);
        }
        return evaluated;
    }

    @Transactional
    public QualityGateStatusResponse updateQualityGate(Long projectId, QualityGateConfigRequest request) {
        Project project = projectService.findProjectOrThrow(projectId);
        projectService.verifyProjectManagementAccess(project);
        User actor = userService.findUserOrThrow(SecurityUtils.getCurrentUserId());

        QualityGateConfiguration config = qualityGateRepository.findByProjectId(projectId)
            .orElseGet(() -> {
                QualityGateConfiguration c = new QualityGateConfiguration();
                c.setProject(project);
                return c;
            });

        config.setMaxCriticalIssues(request.maxCriticalIssues());
        config.setMaxHighIssues(request.maxHighIssues());
        config.setMinTestCoverage(request.minTestCoverage());
        config.setMaxDuplicationPercentage(request.maxDuplicationPercentage());
        config.setMaxTechnicalDebtMinutes(request.maxTechnicalDebtMinutes());
        config.setEnforceSonarQualityGate(request.enforceSonarQualityGate());
        config.setUpdatedBy(actor);
        qualityGateRepository.save(config);

        activityLogService.record(
            project,
            actor,
            "QUALITY_GATE",
            config.getId(),
            "QUALITY_GATE_UPDATED",
            "Updated quality gate thresholds for project " + project.getProjectKey(),
            null
        );
        if (securityMonitoringService != null) {
            securityMonitoringService.recordAdminOrConfigEvent(
                SecurityEventType.CONFIG_CHANGED,
                SecuritySeverity.MEDIUM,
                actor.getId(),
                actor.getUsername(),
                "quality-gate:" + project.getProjectKey(),
                "Updated Quality Gate thresholds for project " + project.getProjectKey(),
                "{\"projectId\":" + project.getId() + ",\"enforceSonarQualityGate\":" + config.isEnforceSonarQualityGate() + "}"
            );
        }

        QualityGateStatusResponse evaluated = evaluateProjectGateInternal(project);
        if (notificationService != null && evaluated.status() == QualityGateStatus.FAILED) {
            notificationService.notifyQualityGateFailed(project, evaluated);
        }
        return evaluated;
    }

    public QualityGateStatusResponse evaluateProjectGateInternal(Project project) {
        QualityGateConfiguration config = qualityGateRepository.findByProjectId(project.getId())
            .orElseGet(() -> defaultConfig(project));
        List<CodeQualitySnapshot> snapshots = snapshotRepository.findByProjectIdOrderByAnalyzedAtDesc(project.getId());
        List<CodeIssue> projectIssues = codeIssueRepository.findByProjectIdIn(List.of(project.getId()));

        return evaluateGateForSnapshots(project, config, snapshots, projectIssues);
    }

    public QualityGateStatusResponse evaluateGateForSnapshots(
            Project project,
            QualityGateConfiguration config,
            List<CodeQualitySnapshot> orderedSnapshotsDesc,
            List<CodeIssue> projectIssues
    ) {
        CodeQualitySnapshot latestSnapshot = orderedSnapshotsDesc.isEmpty() ? null : orderedSnapshotsDesc.get(0);
        if (latestSnapshot == null && projectIssues.isEmpty()) {
            return new QualityGateStatusResponse(
                project.getId(),
                project.getName(),
                QualityGateStatus.NOT_EVALUATED,
                null,
                config.getMaxCriticalIssues(),
                config.getMaxHighIssues(),
                config.getMinTestCoverage(),
                config.getMaxDuplicationPercentage(),
                config.getMaxTechnicalDebtMinutes(),
                config.isEnforceSonarQualityGate(),
                List.of(new QualityGateStatusResponse.CriterionEvaluation(
                    "ANALYSIS_AVAILABILITY",
                    "Code Quality Analysis",
                    "At least 1 analysis run",
                    "Not Analyzed",
                    QualityGateStatus.NOT_EVALUATED,
                    null,
                    "No SonarQube or static analysis snapshots exist yet."
                ))
            );
        }

        List<QualityGateStatusResponse.CriterionEvaluation> criteria = new ArrayList<>();
        boolean anyFailed = false;
        boolean anyEvaluated = false;

        int openCritical = (int) projectIssues.stream()
            .filter(i -> OPEN_STATUSES.contains(i.getStatus()) && i.getSeverity() == CodeIssueSeverity.CRITICAL)
            .count();
        int openHigh = (int) projectIssues.stream()
            .filter(i -> OPEN_STATUSES.contains(i.getStatus()) && i.getSeverity() == CodeIssueSeverity.HIGH)
            .count();

        if (config.getMaxCriticalIssues() != null) {
            Integer actualCritical = projectIssues.isEmpty() && latestSnapshot != null
                ? latestSnapshot.getCriticalIssuesCount()
                : openCritical;
            if (actualCritical == null) {
                criteria.add(unavailableCriterion("MAX_CRITICAL_ISSUES", "Max Critical Issues", "<= " + config.getMaxCriticalIssues()));
            } else {
                anyEvaluated = true;
                boolean passed = actualCritical <= config.getMaxCriticalIssues();
                if (!passed) anyFailed = true;
                criteria.add(new QualityGateStatusResponse.CriterionEvaluation(
                    "MAX_CRITICAL_ISSUES",
                    "Max Critical Issues",
                    "<= " + config.getMaxCriticalIssues(),
                    String.valueOf(actualCritical),
                    passed ? QualityGateStatus.PASSED : QualityGateStatus.FAILED,
                    latestSnapshot != null ? latestSnapshot.getSourceTool().name() : "CODE_ISSUES",
                    passed ? "Within threshold" : "Exceeded critical issue limit"
                ));
            }
        }

        if (config.getMaxHighIssues() != null) {
            Integer actualHigh = projectIssues.isEmpty() && latestSnapshot != null
                ? latestSnapshot.getHighIssuesCount()
                : openHigh;
            if (actualHigh == null) {
                criteria.add(unavailableCriterion("MAX_HIGH_ISSUES", "Max High Issues", "<= " + config.getMaxHighIssues()));
            } else {
                anyEvaluated = true;
                boolean passed = actualHigh <= config.getMaxHighIssues();
                if (!passed) anyFailed = true;
                criteria.add(new QualityGateStatusResponse.CriterionEvaluation(
                    "MAX_HIGH_ISSUES",
                    "Max High Issues",
                    "<= " + config.getMaxHighIssues(),
                    String.valueOf(actualHigh),
                    passed ? QualityGateStatus.PASSED : QualityGateStatus.FAILED,
                    latestSnapshot != null ? latestSnapshot.getSourceTool().name() : "CODE_ISSUES",
                    passed ? "Within threshold" : "Exceeded high-severity issue limit"
                ));
            }
        }

        if (config.getMinTestCoverage() != null) {
            Double cov = latestMetric(orderedSnapshotsDesc, CodeQualitySnapshot::getTestCoveragePercentage);
            if (cov == null) {
                criteria.add(unavailableCriterion("MIN_TEST_COVERAGE", "Minimum Test Coverage", ">= " + config.getMinTestCoverage() + "%"));
            } else {
                anyEvaluated = true;
                boolean passed = cov >= config.getMinTestCoverage();
                if (!passed) anyFailed = true;
                criteria.add(new QualityGateStatusResponse.CriterionEvaluation(
                    "MIN_TEST_COVERAGE",
                    "Minimum Test Coverage",
                    ">= " + config.getMinTestCoverage() + "%",
                    cov + "%",
                    passed ? QualityGateStatus.PASSED : QualityGateStatus.FAILED,
                    sourceForMetric(orderedSnapshotsDesc, s -> s.getTestCoveragePercentage() != null),
                    passed ? "Coverage meets requirement" : "Coverage below minimum threshold"
                ));
            }
        }

        if (config.getMaxDuplicationPercentage() != null) {
            Double dup = latestMetric(orderedSnapshotsDesc, CodeQualitySnapshot::getDuplicationPercentage);
            if (dup == null) {
                criteria.add(unavailableCriterion("MAX_DUPLICATION", "Max Code Duplication", "<= " + config.getMaxDuplicationPercentage() + "%"));
            } else {
                anyEvaluated = true;
                boolean passed = dup <= config.getMaxDuplicationPercentage();
                if (!passed) anyFailed = true;
                criteria.add(new QualityGateStatusResponse.CriterionEvaluation(
                    "MAX_DUPLICATION",
                    "Max Code Duplication",
                    "<= " + config.getMaxDuplicationPercentage() + "%",
                    dup + "%",
                    passed ? QualityGateStatus.PASSED : QualityGateStatus.FAILED,
                    sourceForMetric(orderedSnapshotsDesc, s -> s.getDuplicationPercentage() != null),
                    passed ? "Duplication within limit" : "Duplication exceeded threshold"
                ));
            }
        }

        if (config.getMaxTechnicalDebtMinutes() != null) {
            Integer debt = latestMetric(orderedSnapshotsDesc, CodeQualitySnapshot::getTechnicalDebtMinutes);
            if (debt == null) {
                criteria.add(unavailableCriterion("MAX_TECHNICAL_DEBT", "Max Technical Debt", "<= " + config.getMaxTechnicalDebtMinutes() + " min"));
            } else {
                anyEvaluated = true;
                boolean passed = debt <= config.getMaxTechnicalDebtMinutes();
                if (!passed) anyFailed = true;
                criteria.add(new QualityGateStatusResponse.CriterionEvaluation(
                    "MAX_TECHNICAL_DEBT",
                    "Max Technical Debt",
                    "<= " + config.getMaxTechnicalDebtMinutes() + " min",
                    debt + " min",
                    passed ? QualityGateStatus.PASSED : QualityGateStatus.FAILED,
                    sourceForMetric(orderedSnapshotsDesc, s -> s.getTechnicalDebtMinutes() != null),
                    passed ? "Technical debt within budget" : "Technical debt exceeded budget"
                ));
            }
        }

        if (config.isEnforceSonarQualityGate() && latestSnapshot != null && latestSnapshot.getQualityGateStatus() != QualityGateStatus.NOT_EVALUATED) {
            anyEvaluated = true;
            boolean passed = latestSnapshot.getQualityGateStatus() == QualityGateStatus.PASSED;
            if (!passed) anyFailed = true;
            criteria.add(new QualityGateStatusResponse.CriterionEvaluation(
                "SONAR_QUALITY_GATE",
                "External Quality Gate",
                "PASSED",
                latestSnapshot.getQualityGateStatus().name(),
                latestSnapshot.getQualityGateStatus(),
                latestSnapshot.getSourceTool().name(),
                passed ? "External gate passed" : "External gate reported failure"
            ));
        }

        QualityGateStatus overall = !anyEvaluated
            ? QualityGateStatus.NOT_EVALUATED
            : (anyFailed ? QualityGateStatus.FAILED : QualityGateStatus.PASSED);

        Instant evaluatedAt = latestSnapshot != null ? latestSnapshot.getAnalyzedAt() : Instant.now();

        return new QualityGateStatusResponse(
            project.getId(),
            project.getName(),
            overall,
            evaluatedAt,
            config.getMaxCriticalIssues(),
            config.getMaxHighIssues(),
            config.getMinTestCoverage(),
            config.getMaxDuplicationPercentage(),
            config.getMaxTechnicalDebtMinutes(),
            config.isEnforceSonarQualityGate(),
            criteria
        );
    }

    private QualityGateConfiguration defaultConfig(Project project) {
        QualityGateConfiguration config = new QualityGateConfiguration();
        config.setProject(project);
        config.setMaxCriticalIssues(0);
        config.setMaxHighIssues(5);
        config.setMinTestCoverage(70.0);
        config.setMaxDuplicationPercentage(5.0);
        config.setEnforceSonarQualityGate(true);
        return config;
    }

    private QualityGateStatusResponse.CriterionEvaluation unavailableCriterion(String code, String label, String threshold) {
        return new QualityGateStatusResponse.CriterionEvaluation(
            code,
            label,
            threshold,
            "Unavailable",
            QualityGateStatus.NOT_EVALUATED,
            null,
            "Metric not reported by configured analysis tools"
        );
    }

    private <T> T latestMetric(List<CodeQualitySnapshot> snapshots, java.util.function.Function<CodeQualitySnapshot, T> extractor) {
        for (CodeQualitySnapshot s : snapshots) {
            T val = extractor.apply(s);
            if (val != null) return val;
        }
        return null;
    }

    private String sourceForMetric(List<CodeQualitySnapshot> snapshots, java.util.function.Predicate<CodeQualitySnapshot> matcher) {
        for (CodeQualitySnapshot s : snapshots) {
            if (matcher.test(s)) return s.getSourceTool().name();
        }
        return null;
    }
}
