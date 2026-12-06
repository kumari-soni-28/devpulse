package com.devpulse.service;

import com.devpulse.dto.request.CodeIssueAssignRequest;
import com.devpulse.dto.request.TechnicalDebtCreateRequest;
import com.devpulse.dto.request.TechnicalDebtUpdateRequest;
import com.devpulse.dto.response.PagedResponse;
import com.devpulse.dto.response.TechnicalDebtRecordResponse;
import com.devpulse.dto.response.TechnicalDebtSummaryResponse;
import com.devpulse.entity.*;
import com.devpulse.entity.enums.*;
import com.devpulse.exception.BadRequestException;
import com.devpulse.exception.ResourceNotFoundException;
import com.devpulse.mapper.CodeQualityMapper;
import com.devpulse.repository.CodeIssueRepository;
import com.devpulse.repository.CodeQualitySnapshotRepository;
import com.devpulse.repository.RepositoryEntityRepository;
import com.devpulse.repository.TechnicalDebtRecordRepository;
import com.devpulse.security.SecurityUtils;
import jakarta.persistence.criteria.Predicate;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.temporal.WeekFields;
import java.util.*;

@Service
public class TechnicalDebtService {

    private static final DateTimeFormatter MONTH_FORMAT = DateTimeFormatter.ofPattern("MMM yyyy", Locale.US);
    private static final Set<TechnicalDebtStatus> OPEN_DEBT_STATUSES = Set.of(
        TechnicalDebtStatus.OPEN, TechnicalDebtStatus.IN_PROGRESS, TechnicalDebtStatus.DEFERRED
    );
    private static final Set<CodeIssueStatus> OPEN_ISSUE_STATUSES = Set.of(
        CodeIssueStatus.OPEN, CodeIssueStatus.IN_PROGRESS
    );

    private final TechnicalDebtRecordRepository debtRepository;
    private final CodeQualitySnapshotRepository snapshotRepository;
    private final CodeIssueRepository codeIssueRepository;
    private final RepositoryEntityRepository repositoryEntityRepository;
    private final ProjectService projectService;
    private final UserService userService;
    private final ActivityLogService activityLogService;
    private final CodeQualityMapper mapper;

    public TechnicalDebtService(
            TechnicalDebtRecordRepository debtRepository,
            CodeQualitySnapshotRepository snapshotRepository,
            CodeIssueRepository codeIssueRepository,
            RepositoryEntityRepository repositoryEntityRepository,
            ProjectService projectService,
            UserService userService,
            ActivityLogService activityLogService,
            CodeQualityMapper mapper
    ) {
        this.debtRepository = debtRepository;
        this.snapshotRepository = snapshotRepository;
        this.codeIssueRepository = codeIssueRepository;
        this.repositoryEntityRepository = repositoryEntityRepository;
        this.projectService = projectService;
        this.userService = userService;
        this.activityLogService = activityLogService;
        this.mapper = mapper;
    }

    @Transactional(readOnly = true)
    public TechnicalDebtSummaryResponse getDebtSummary(
            Long projectId,
            Long repositoryId,
            String language,
            CodeIssueSeverity severity,
            String period
    ) {
        List<Long> allowedProjectIds = resolveScopedProjects(projectId, repositoryId);
        if (allowedProjectIds != null && allowedProjectIds.isEmpty()) {
            return emptySummary();
        }

        List<TechnicalDebtRecord> records = debtRepository.findAll(buildSpec(
            allowedProjectIds, projectId, repositoryId, null, severity, language, null
        ));
        List<CodeIssue> projectIssues = allowedProjectIds == null
            ? codeIssueRepository.findAll((Specification<CodeIssue>) null)
            : codeIssueRepository.findByProjectIdIn(allowedProjectIds);
        List<CodeQualitySnapshot> snapshots = allowedProjectIds == null
            ? snapshotRepository.findAllByOrderByAnalyzedAtAsc()
            : snapshotRepository.findByProjectIdInOrderByAnalyzedAtAsc(allowedProjectIds);

        List<CodeIssue> filteredIssues = projectIssues.stream()
            .filter(i -> repositoryId == null || (i.getRepository() != null && repositoryId.equals(i.getRepository().getId())))
            .filter(i -> !StringUtils.hasText(language) || language.equalsIgnoreCase(i.getProgrammingLanguage()))
            .filter(i -> severity == null || i.getSeverity() == severity)
            .toList();

        List<CodeQualitySnapshot> filteredSnapshots = snapshots.stream()
            .filter(s -> repositoryId == null || (s.getRepository() != null && repositoryId.equals(s.getRepository().getId())))
            .filter(s -> !StringUtils.hasText(language) || language.equalsIgnoreCase(s.getProgrammingLanguage()))
            .toList();

        boolean hasData = !records.isEmpty() || !filteredSnapshots.isEmpty() || !filteredIssues.isEmpty();
        if (!hasData) {
            return emptySummary();
        }

        int outstandingMinutes = 0;
        int resolvedMinutes = 0;
        long estimatedCount = 0;
        long exactCount = 0;

        Map<Long, RepoDebtAcc> byRepo = new LinkedHashMap<>();
        Map<String, LangDebtAcc> byLang = new LinkedHashMap<>();
        Map<CodeIssueSeverity, SevDebtAcc> bySev = new EnumMap<>(CodeIssueSeverity.class);

        for (TechnicalDebtRecord rec : records) {
            int orig = rec.getEstimatedMinutes() != null ? rec.getEstimatedMinutes() : 0;
            boolean isResolved = rec.getRemediationStatus() == TechnicalDebtStatus.RESOLVED
                || rec.getRemediationStatus() == TechnicalDebtStatus.WONT_FIX;
            int rem = isResolved ? 0 : (rec.getRemainingMinutes() != null ? rec.getRemainingMinutes() : orig);
            int res = Math.max(0, orig - rem);

            outstandingMinutes += rem;
            resolvedMinutes += res;
            if (rec.isEstimated()) {
                estimatedCount++;
            } else if (rec.getEstimatedMinutes() != null) {
                exactCount++;
            }

            if (rec.getRepository() != null) {
                RepoDebtAcc acc = byRepo.computeIfAbsent(
                    rec.getRepository().getId(),
                    id -> new RepoDebtAcc(id, rec.getRepository().getFullName(), rec.getProject().getName())
                );
                acc.outstanding += rem;
                acc.resolved += res;
                if (!isResolved) acc.openItems++;
            }

            String langKey = StringUtils.hasText(rec.getProgrammingLanguage()) ? rec.getProgrammingLanguage() : "Unspecified";
            LangDebtAcc langAcc = byLang.computeIfAbsent(langKey, LangDebtAcc::new);
            langAcc.outstanding += rem;
            langAcc.resolved += res;
            langAcc.count++;

            SevDebtAcc sevAcc = bySev.computeIfAbsent(rec.getSeverity(), SevDebtAcc::new);
            sevAcc.outstanding += rem;
            if (!isResolved) sevAcc.openItems++;
        }

        // If snapshots hold Sonar sqale_index without individual issue debt breakdown, reflect snapshot total
        if (records.isEmpty() && !filteredSnapshots.isEmpty()) {
            Map<String, CodeQualitySnapshot> latestByScope = new LinkedHashMap<>();
            for (CodeQualitySnapshot s : filteredSnapshots) {
                String scopeKey = s.getProject().getId() + ":" + (s.getRepository() != null ? s.getRepository().getId() : "proj") + ":" + s.getSourceTool();
                latestByScope.put(scopeKey, s);
            }
            for (CodeQualitySnapshot s : latestByScope.values()) {
                if (s.getTechnicalDebtMinutes() != null) {
                    outstandingMinutes += s.getTechnicalDebtMinutes();
                    exactCount++;
                }
            }
        }

        long unresolvedCodeSmells = filteredIssues.stream()
            .filter(i -> OPEN_ISSUE_STATUSES.contains(i.getStatus()) && i.getCategory() == CodeIssueCategory.CODE_SMELL)
            .count();
        long maintainabilityCount = records.stream()
            .filter(r -> OPEN_DEBT_STATUSES.contains(r.getRemediationStatus())
                && ("MAINTAINABILITY".equalsIgnoreCase(r.getCategory()) || "CODE_SMELL".equalsIgnoreCase(r.getCategory())))
            .count();
        if (maintainabilityCount == 0) {
            maintainabilityCount = unresolvedCodeSmells;
        }

        boolean monthly = "MONTHLY".equalsIgnoreCase(period);
        Map<String, TrendAcc> trendBuckets = new LinkedHashMap<>();
        for (CodeQualitySnapshot s : filteredSnapshots) {
            String label = bucketLabel(s.getAnalyzedAt(), monthly);
            TrendAcc acc = trendBuckets.computeIfAbsent(label, TrendAcc::new);
            if (s.getTechnicalDebtMinutes() != null) {
                acc.outstanding += s.getTechnicalDebtMinutes();
            }
            acc.snapshots++;
        }
        if (trendBuckets.isEmpty()) {
            for (TechnicalDebtRecord rec : records) {
                String label = bucketLabel(rec.getCreatedAt(), monthly);
                TrendAcc acc = trendBuckets.computeIfAbsent(label, TrendAcc::new);
                int orig = rec.getEstimatedMinutes() != null ? rec.getEstimatedMinutes() : 0;
                boolean isResolved = rec.getRemediationStatus() == TechnicalDebtStatus.RESOLVED
                    || rec.getRemediationStatus() == TechnicalDebtStatus.WONT_FIX;
                int rem = isResolved ? 0 : (rec.getRemainingMinutes() != null ? rec.getRemainingMinutes() : orig);
                acc.outstanding += rem;
                acc.resolved += Math.max(0, orig - rem);
            }
        }

        return new TechnicalDebtSummaryResponse(
            true,
            outstandingMinutes + resolvedMinutes,
            outstandingMinutes,
            resolvedMinutes,
            records.size(),
            unresolvedCodeSmells,
            maintainabilityCount,
            estimatedCount,
            exactCount,
            byRepo.values().stream()
                .map(r -> new TechnicalDebtSummaryResponse.RepositoryDebtItem(
                    r.repoId, r.repoName, r.projectName, r.outstanding, r.resolved, r.openItems
                ))
                .toList(),
            byLang.values().stream()
                .map(l -> new TechnicalDebtSummaryResponse.LanguageDebtItem(l.lang, l.outstanding, l.resolved, l.count))
                .toList(),
            bySev.values().stream()
                .map(s -> new TechnicalDebtSummaryResponse.SeverityDebtItem(s.sev.name(), s.outstanding, s.openItems))
                .toList(),
            trendBuckets.values().stream()
                .map(t -> new TechnicalDebtSummaryResponse.DebtTrendPoint(t.period, t.outstanding, t.resolved, t.snapshots))
                .toList()
        );
    }

    @Transactional(readOnly = true)
    public PagedResponse<TechnicalDebtRecordResponse> getDebtRecords(
            Long projectId,
            Long repositoryId,
            TechnicalDebtStatus status,
            CodeIssueSeverity severity,
            String language,
            String search,
            Pageable pageable
    ) {
        List<Long> allowedProjectIds = resolveScopedProjects(projectId, repositoryId);
        if (allowedProjectIds != null && allowedProjectIds.isEmpty()) {
            return PagedResponse.from(Page.empty(pageable), mapper::toDebtResponse);
        }
        Page<TechnicalDebtRecord> page = debtRepository.findAll(
            buildSpec(allowedProjectIds, projectId, repositoryId, status, severity, language, search),
            pageable
        );
        return PagedResponse.from(page, mapper::toDebtResponse);
    }

    @Transactional
    public TechnicalDebtRecordResponse createDebtRecord(TechnicalDebtCreateRequest request) {
        Project project = projectService.findProjectOrThrow(request.projectId());
        projectService.verifyProjectContributorAccess(project);
        User actor = userService.findUserOrThrow(SecurityUtils.getCurrentUserId());

        Repository repo = null;
        if (request.repositoryId() != null) {
            repo = repositoryEntityRepository.findById(request.repositoryId())
                .orElseThrow(() -> new ResourceNotFoundException("Repository not found with id: " + request.repositoryId()));
            if (!repo.getProject().getId().equals(project.getId())) {
                throw new BadRequestException("Repository does not belong to project " + project.getProjectKey());
            }
        }

        CodeIssue linkedIssue = null;
        if (request.codeIssueId() != null) {
            linkedIssue = codeIssueRepository.findWithDetailsById(request.codeIssueId())
                .orElseThrow(() -> new ResourceNotFoundException("Code issue not found with id: " + request.codeIssueId()));
            if (!linkedIssue.getProject().getId().equals(project.getId())) {
                throw new BadRequestException("Code issue does not belong to project " + project.getProjectKey());
            }
            if (debtRepository.findByCodeIssueId(linkedIssue.getId()).isPresent()) {
                throw new BadRequestException("Technical debt remediation record already exists for code issue " + linkedIssue.getId());
            }
            if (repo == null) {
                repo = linkedIssue.getRepository();
            }
        }

        User assignee = resolveAssignee(request.assigneeId(), project);

        TechnicalDebtRecord record = new TechnicalDebtRecord();
        record.setProject(project);
        record.setRepository(repo);
        record.setCodeIssue(linkedIssue);
        record.setAssignee(assignee);
        record.setCreatedBy(actor);
        record.setTitle(request.title().trim());
        record.setDescription(request.description() != null ? request.description().trim() : null);
        record.setProgrammingLanguage(StringUtils.hasText(request.programmingLanguage())
            ? request.programmingLanguage().trim()
            : (linkedIssue != null ? linkedIssue.getProgrammingLanguage() : null));
        record.setSeverity(request.severity());
        record.setCategory(request.category().trim().toUpperCase(Locale.ROOT));
        record.setSourceTool(linkedIssue != null ? linkedIssue.getDetectionSource() : AnalysisProvider.MANUAL);
        record.setEstimatedMinutes(request.estimatedMinutes());
        record.setEstimated(request.estimatedMinutes() != null && request.estimated());
        record.setRemainingMinutes(request.estimatedMinutes());
        record.setRemediationStatus(TechnicalDebtStatus.OPEN);
        record.setNotes(request.notes() != null ? request.notes().trim() : null);

        TechnicalDebtRecord saved = debtRepository.save(record);
        activityLogService.record(
            project,
            actor,
            "TECHNICAL_DEBT",
            saved.getId(),
            "TECH_DEBT_CREATED",
            "Created technical debt item '" + saved.getTitle() + "'",
            null
        );
        return mapper.toDebtResponse(saved);
    }

    @Transactional
    public TechnicalDebtRecordResponse assignDebtRecord(Long id, CodeIssueAssignRequest request) {
        TechnicalDebtRecord record = findOrThrow(id);
        projectService.verifyProjectContributorAccess(record.getProject());
        User actor = userService.findUserOrThrow(SecurityUtils.getCurrentUserId());
        User assignee = request != null ? resolveAssignee(request.assigneeId(), record.getProject()) : null;

        record.setAssignee(assignee);
        TechnicalDebtRecord saved = debtRepository.save(record);
        activityLogService.record(
            record.getProject(),
            actor,
            "TECHNICAL_DEBT",
            saved.getId(),
            "TECH_DEBT_ASSIGNED",
            assignee != null
                ? "Assigned technical debt item '" + saved.getTitle() + "' to " + assignee.getUsername()
                : "Unassigned technical debt item '" + saved.getTitle() + "'",
            null
        );
        return mapper.toDebtResponse(saved);
    }

    @Transactional
    public TechnicalDebtRecordResponse updateDebtRecord(Long id, TechnicalDebtUpdateRequest request) {
        TechnicalDebtRecord record = findOrThrow(id);
        projectService.verifyProjectContributorAccess(record.getProject());
        User actor = userService.findUserOrThrow(SecurityUtils.getCurrentUserId());

        record.setRemediationStatus(request.remediationStatus());
        if (request.notes() != null) {
            record.setNotes(request.notes().trim());
        }
        if (request.remediationStatus() == TechnicalDebtStatus.RESOLVED
                || request.remediationStatus() == TechnicalDebtStatus.WONT_FIX) {
            record.setRemainingMinutes(0);
            if (record.getResolvedAt() == null) {
                record.setResolvedAt(Instant.now());
            }
        } else {
            record.setResolvedAt(null);
            if (request.remainingMinutes() != null) {
                record.setRemainingMinutes(request.remainingMinutes());
            }
        }

        TechnicalDebtRecord saved = debtRepository.save(record);
        activityLogService.record(
            record.getProject(),
            actor,
            "TECHNICAL_DEBT",
            saved.getId(),
            "TECH_DEBT_UPDATED",
            "Updated technical debt '" + saved.getTitle() + "' to " + saved.getRemediationStatus(),
            null
        );
        return mapper.toDebtResponse(saved);
    }

    private TechnicalDebtRecord findOrThrow(Long id) {
        return debtRepository.findWithDetailsById(id)
            .orElseThrow(() -> new ResourceNotFoundException("Technical debt record not found with id: " + id));
    }

    private User resolveAssignee(Long assigneeId, Project project) {
        if (assigneeId == null) {
            return null;
        }
        User assignee = userService.findUserOrThrow(assigneeId);
        if (!assignee.isActive()) {
            throw new BadRequestException("Cannot assign technical debt to an inactive user");
        }
        return assignee;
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

    private Specification<TechnicalDebtRecord> buildSpec(
            List<Long> allowedProjectIds,
            Long projectId,
            Long repositoryId,
            TechnicalDebtStatus status,
            CodeIssueSeverity severity,
            String language,
            String search
    ) {
        return (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (allowedProjectIds != null) {
                predicates.add(root.get("project").get("id").in(allowedProjectIds));
            }
            if (projectId != null) {
                predicates.add(cb.equal(root.get("project").get("id"), projectId));
            }
            if (repositoryId != null) {
                predicates.add(cb.equal(root.get("repository").get("id"), repositoryId));
            }
            if (status != null) {
                predicates.add(cb.equal(root.get("remediationStatus"), status));
            }
            if (severity != null) {
                predicates.add(cb.equal(root.get("severity"), severity));
            }
            if (StringUtils.hasText(language)) {
                predicates.add(cb.equal(cb.lower(root.get("programmingLanguage")), language.trim().toLowerCase(Locale.ROOT)));
            }
            if (StringUtils.hasText(search)) {
                String pattern = "%" + search.trim().toLowerCase(Locale.ROOT) + "%";
                predicates.add(cb.or(
                    cb.like(cb.lower(root.get("title")), pattern),
                    cb.like(cb.lower(root.get("category")), pattern),
                    cb.like(cb.lower(root.get("notes")), pattern)
                ));
            }
            return cb.and(predicates.toArray(Predicate[]::new));
        };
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

    private TechnicalDebtSummaryResponse emptySummary() {
        return new TechnicalDebtSummaryResponse(
            false, 0, 0, 0, 0, 0, 0, 0, 0,
            List.of(), List.of(), List.of(), List.of()
        );
    }

    private static class RepoDebtAcc {
        final Long repoId;
        final String repoName;
        final String projectName;
        int outstanding;
        int resolved;
        long openItems;

        RepoDebtAcc(Long repoId, String repoName, String projectName) {
            this.repoId = repoId;
            this.repoName = repoName;
            this.projectName = projectName;
        }
    }

    private static class LangDebtAcc {
        final String lang;
        int outstanding;
        int resolved;
        long count;

        LangDebtAcc(String lang) {
            this.lang = lang;
        }
    }

    private static class SevDebtAcc {
        final CodeIssueSeverity sev;
        int outstanding;
        long openItems;

        SevDebtAcc(CodeIssueSeverity sev) {
            this.sev = sev;
        }
    }

    private static class TrendAcc {
        final String period;
        int outstanding;
        int resolved;
        long snapshots;

        TrendAcc(String period) {
            this.period = period;
        }
    }
}
