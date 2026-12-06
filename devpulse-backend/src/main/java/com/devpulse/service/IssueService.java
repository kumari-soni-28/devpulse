package com.devpulse.service;

import com.devpulse.dto.request.*;
import com.devpulse.dto.response.IssueHistoryResponse;
import com.devpulse.dto.response.IssueResponse;
import com.devpulse.dto.response.PagedResponse;
import com.devpulse.entity.Issue;
import com.devpulse.entity.IssueHistory;
import com.devpulse.entity.Project;
import com.devpulse.entity.Repository;
import com.devpulse.entity.User;
import com.devpulse.entity.enums.IssueStatus;
import com.devpulse.entity.enums.Priority;
import com.devpulse.entity.enums.Severity;
import com.devpulse.exception.BadRequestException;
import com.devpulse.exception.ResourceNotFoundException;
import com.devpulse.mapper.IssueMapper;
import com.devpulse.repository.IssueHistoryRepository;
import com.devpulse.repository.IssueRepository;
import com.devpulse.security.SecurityUtils;
import jakarta.persistence.criteria.Predicate;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

@Service
public class IssueService {

    private final IssueRepository issueRepository;
    private final IssueHistoryRepository issueHistoryRepository;
    private final ProjectService projectService;
    private final RepositoryService repositoryService;
    private final UserService userService;
    private final IssueMapper issueMapper;
    private final ActivityLogService activityLogService;

    public IssueService(
            IssueRepository issueRepository,
            IssueHistoryRepository issueHistoryRepository,
            ProjectService projectService,
            RepositoryService repositoryService,
            UserService userService,
            IssueMapper issueMapper,
            ActivityLogService activityLogService
    ) {
        this.issueRepository = issueRepository;
        this.issueHistoryRepository = issueHistoryRepository;
        this.projectService = projectService;
        this.repositoryService = repositoryService;
        this.userService = userService;
        this.issueMapper = issueMapper;
        this.activityLogService = activityLogService;
    }

    @Transactional
    public IssueResponse createIssue(IssueCreateRequest request) {
        Project project = projectService.findProjectOrThrow(request.projectId());
        projectService.verifyProjectContributorAccess(project);
        Repository repository = resolveProjectRepository(project, request.repositoryId());
        User reporter = userService.findUserOrThrow(SecurityUtils.getCurrentUserId());
        User assignee = request.assigneeId() != null ? userService.findUserOrThrow(request.assigneeId()) : null;

        Issue issue = new Issue();
        issue.setProject(project);
        issue.setRepository(repository);
        issue.setReporter(reporter);
        issue.setAssignee(assignee);
        issue.setIssueKey(generateUniqueIssueKey(project));
        issue.setTitle(request.title().trim());
        issue.setDescription(request.description());
        issue.setIssueType(request.issueType());
        issue.setStatus(IssueStatus.OPEN);
        issue.setPriority(request.priority());
        issue.setSeverity(request.severity());
        issue.setDueDate(request.dueDate());

        Issue saved = issueRepository.save(issue);
        recordHistory(saved, reporter, "CREATED", "status", null, IssueStatus.OPEN.name(),
            "Issue created with priority " + saved.getPriority());
        if (assignee != null) {
            recordHistory(saved, reporter, "ASSIGNED", "assignee", "Unassigned", assignee.getUsername(),
                "Initial assignment on creation");
        }
        activityLogService.record(project, reporter, "ISSUE", saved.getId(), "ISSUE_CREATED",
            "Created issue " + saved.getIssueKey() + ": " + saved.getTitle(), null);

        return issueMapper.toResponse(saved);
    }

    @Transactional(readOnly = true)
    public PagedResponse<IssueResponse> getIssues(
            Long projectId,
            Long repositoryId,
            IssueStatus status,
            Priority priority,
            Severity severity,
            Long assigneeId,
            Boolean overdue,
            String search,
            Pageable pageable
    ) {
        List<Long> accessibleProjectIds = null;
        if (projectId != null) {
            projectService.verifyProjectMemberAccess(projectService.findProjectOrThrow(projectId));
        } else {
            accessibleProjectIds = projectService.getAccessibleProjectIdsForCurrentUser();
            if (accessibleProjectIds != null && accessibleProjectIds.isEmpty()) {
                return PagedResponse.from(Page.empty(pageable), issueMapper::toResponse);
            }
        }
        final List<Long> scopedIds = accessibleProjectIds;
        Specification<Issue> spec = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (projectId != null) {
                predicates.add(cb.equal(root.get("project").get("id"), projectId));
            } else if (scopedIds != null) {
                predicates.add(root.get("project").get("id").in(scopedIds));
            }
            if (repositoryId != null) {
                predicates.add(cb.equal(root.get("repository").get("id"), repositoryId));
            }
            if (status != null) {
                predicates.add(cb.equal(root.get("status"), status));
            }
            if (priority != null) {
                predicates.add(cb.equal(root.get("priority"), priority));
            }
            if (severity != null) {
                predicates.add(cb.equal(root.get("severity"), severity));
            }
            if (assigneeId != null) {
                predicates.add(cb.equal(root.get("assignee").get("id"), assigneeId));
            }
            if (Boolean.TRUE.equals(overdue)) {
                predicates.add(cb.lessThan(root.get("dueDate"), LocalDate.now()));
                predicates.add(cb.not(root.get("status").in(IssueStatus.RESOLVED, IssueStatus.CLOSED)));
            }
            if (StringUtils.hasText(search)) {
                String pattern = "%" + search.trim().toLowerCase() + "%";
                predicates.add(cb.or(
                    cb.like(cb.lower(root.get("issueKey")), pattern),
                    cb.like(cb.lower(root.get("title")), pattern),
                    cb.like(cb.lower(root.get("description")), pattern)
                ));
            }
            return cb.and(predicates.toArray(Predicate[]::new));
        };

        Page<Issue> page = issueRepository.findAll(spec, pageable);
        return PagedResponse.from(page, issueMapper::toResponse);
    }

    @Transactional(readOnly = true)
    public IssueResponse getIssueById(Long id) {
        Issue issue = findIssueOrThrow(id);
        projectService.verifyProjectMemberAccess(issue.getProject());
        return issueMapper.toResponse(issue);
    }

    @Transactional(readOnly = true)
    public List<IssueHistoryResponse> getIssueHistory(Long id) {
        Issue issue = findIssueOrThrow(id);
        projectService.verifyProjectMemberAccess(issue.getProject());
        return issueHistoryRepository.findByIssueIdOrderByCreatedAtDesc(id).stream()
            .map(issueMapper::toHistoryResponse)
            .toList();
    }

    @Transactional
    public IssueResponse updateIssue(Long id, IssueUpdateRequest request) {
        Issue issue = findIssueOrThrow(id);
        projectService.verifyProjectContributorAccess(issue.getProject());
        User actor = userService.findUserOrThrow(SecurityUtils.getCurrentUserId());

        IssueStatus prevStatus = issue.getStatus();
        Priority prevPriority = issue.getPriority();
        String prevAssignee = issue.getAssignee() != null ? issue.getAssignee().getUsername() : "Unassigned";

        User newAssignee = request.assigneeId() != null ? userService.findUserOrThrow(request.assigneeId()) : null;
        String newAssigneeName = newAssignee != null ? newAssignee.getUsername() : "Unassigned";

        issue.setRepository(resolveProjectRepository(issue.getProject(), request.repositoryId()));
        issue.setAssignee(newAssignee);
        issue.setTitle(request.title().trim());
        issue.setDescription(request.description());
        issue.setIssueType(request.issueType());
        issue.setPriority(request.priority());
        issue.setSeverity(request.severity());
        issue.setDueDate(request.dueDate());
        applyStatusTransition(issue, request.status(), request.resolutionNotes(), actor);

        Issue updated = issueRepository.save(issue);
        if (prevStatus != updated.getStatus()) {
            recordHistory(updated, actor, "STATUS_CHANGED", "status", prevStatus.name(), updated.getStatus().name(), request.resolutionNotes());
        }
        if (prevPriority != updated.getPriority()) {
            recordHistory(updated, actor, "PRIORITY_CHANGED", "priority", prevPriority.name(), updated.getPriority().name(), null);
        }
        if (!Objects.equals(prevAssignee, newAssigneeName)) {
            recordHistory(updated, actor, "ASSIGNED", "assignee", prevAssignee, newAssigneeName, null);
        }

        activityLogService.record(updated.getProject(), actor, "ISSUE", updated.getId(), "ISSUE_UPDATED",
            "Updated issue " + updated.getIssueKey(), null);

        return issueMapper.toResponse(updated);
    }

    @Transactional
    public IssueResponse assignIssue(Long id, IssueAssignRequest request) {
        Issue issue = findIssueOrThrow(id);
        projectService.verifyProjectContributorAccess(issue.getProject());
        User assignee = userService.findUserOrThrow(request.assigneeId());
        User actor = userService.findUserOrThrow(SecurityUtils.getCurrentUserId());
        String prevAssignee = issue.getAssignee() != null ? issue.getAssignee().getUsername() : "Unassigned";

        issue.setAssignee(assignee);
        Issue updated = issueRepository.save(issue);

        recordHistory(updated, actor, "ASSIGNED", "assignee", prevAssignee, assignee.getUsername(), null);
        activityLogService.record(updated.getProject(), actor, "ISSUE", updated.getId(), "ISSUE_ASSIGNED",
            "Assigned issue " + updated.getIssueKey() + " to " + assignee.getUsername(), null);

        return issueMapper.toResponse(updated);
    }

    @Transactional
    public IssueResponse updateIssueStatus(Long id, IssueStatusUpdateRequest request) {
        Issue issue = findIssueOrThrow(id);
        projectService.verifyProjectContributorAccess(issue.getProject());
        User actor = userService.findUserOrThrow(SecurityUtils.getCurrentUserId());
        IssueStatus previous = issue.getStatus();

        applyStatusTransition(issue, request.status(), request.resolutionNotes(), actor);
        Issue updated = issueRepository.save(issue);

        recordHistory(updated, actor, "STATUS_CHANGED", "status", previous.name(), updated.getStatus().name(), request.resolutionNotes());
        activityLogService.record(updated.getProject(), actor, "ISSUE", updated.getId(), "ISSUE_STATUS_CHANGED",
            "Changed issue " + updated.getIssueKey() + " status from " + previous + " to " + updated.getStatus(), null);

        return issueMapper.toResponse(updated);
    }

    @Transactional
    public IssueResponse updateIssuePriority(Long id, IssuePriorityUpdateRequest request) {
        Issue issue = findIssueOrThrow(id);
        projectService.verifyProjectContributorAccess(issue.getProject());
        User actor = userService.findUserOrThrow(SecurityUtils.getCurrentUserId());
        Priority previous = issue.getPriority();

        issue.setPriority(request.priority());
        Issue updated = issueRepository.save(issue);

        recordHistory(updated, actor, "PRIORITY_CHANGED", "priority", previous.name(), updated.getPriority().name(), null);
        activityLogService.record(updated.getProject(), actor, "ISSUE", updated.getId(), "ISSUE_PRIORITY_CHANGED",
            "Changed issue " + updated.getIssueKey() + " priority from " + previous + " to " + updated.getPriority(), null);

        return issueMapper.toResponse(updated);
    }

    @Transactional
    public void deleteIssue(Long id) {
        Issue issue = findIssueOrThrow(id);
        projectService.verifyProjectContributorAccess(issue.getProject());
        Project project = issue.getProject();
        String key = issue.getIssueKey();
        issueRepository.delete(issue);

        User actor = userService.findUserOrThrow(SecurityUtils.getCurrentUserId());
        activityLogService.record(project, actor, "ISSUE", id, "ISSUE_DELETED",
            "Deleted issue " + key, null);
    }

    public Issue findIssueOrThrow(Long id) {
        return issueRepository.findById(id)
            .orElseThrow(() -> new ResourceNotFoundException("Issue not found with id: " + id));
    }

    private void recordHistory(
            Issue issue,
            User actor,
            String eventType,
            String fieldName,
            String fromValue,
            String toValue,
            String notes
    ) {
        IssueHistory history = new IssueHistory();
        history.setIssue(issue);
        history.setChangedBy(actor);
        history.setEventType(eventType);
        history.setFieldName(fieldName);
        history.setFromValue(fromValue);
        history.setToValue(toValue);
        history.setNotes(StringUtils.hasText(notes) ? notes.trim() : null);
        issueHistoryRepository.save(history);
    }

    private Repository resolveProjectRepository(Project project, Long repositoryId) {
        if (repositoryId == null) {
            return null;
        }
        Repository repository = repositoryService.findRepositoryOrThrow(repositoryId);
        if (!repository.getProject().getId().equals(project.getId())) {
            throw new BadRequestException("Repository does not belong to project " + project.getProjectKey());
        }
        return repository;
    }

    private void applyStatusTransition(Issue issue, IssueStatus newStatus, String resolutionNotes, User actor) {
        issue.setStatus(newStatus);
        if (newStatus == IssueStatus.RESOLVED || newStatus == IssueStatus.CLOSED) {
            if (issue.getResolvedAt() == null) {
                issue.setResolvedAt(Instant.now());
            }
            if (issue.getResolvedBy() == null) {
                issue.setResolvedBy(actor);
            }
            if (StringUtils.hasText(resolutionNotes)) {
                issue.setResolutionNotes(resolutionNotes.trim());
            }
        } else {
            issue.setResolvedAt(null);
            issue.setResolvedBy(null);
            if (resolutionNotes != null) {
                issue.setResolutionNotes(resolutionNotes);
            }
        }
    }

    private String generateUniqueIssueKey(Project project) {
        long sequence = issueRepository.countByProjectId(project.getId()) + 1;
        String candidate = project.getProjectKey() + "-" + sequence;
        while (issueRepository.existsByIssueKeyIgnoreCase(candidate)) {
            sequence++;
            candidate = project.getProjectKey() + "-" + sequence;
        }
        return candidate;
    }
}
