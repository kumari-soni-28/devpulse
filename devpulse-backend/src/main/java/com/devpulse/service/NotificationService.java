package com.devpulse.service;

import com.devpulse.dto.response.NotificationResponse;
import com.devpulse.dto.response.NotificationUnreadCountResponse;
import com.devpulse.dto.response.PagedResponse;
import com.devpulse.dto.response.QualityGateStatusResponse;
import com.devpulse.entity.Notification;
import com.devpulse.entity.Project;
import com.devpulse.entity.ProjectMember;
import com.devpulse.entity.PullRequest;
import com.devpulse.entity.Task;
import com.devpulse.entity.User;
import com.devpulse.entity.enums.NotificationSeverity;
import com.devpulse.entity.enums.NotificationType;
import com.devpulse.entity.enums.ProjectRole;
import com.devpulse.entity.enums.PullRequestState;
import com.devpulse.entity.enums.QualityGateStatus;
import com.devpulse.entity.enums.RoleName;
import com.devpulse.exception.ResourceNotFoundException;
import com.devpulse.mapper.NotificationMapper;
import com.devpulse.repository.NotificationRepository;
import com.devpulse.repository.ProjectMemberRepository;
import com.devpulse.repository.TaskRepository;
import com.devpulse.repository.UserRepository;
import com.devpulse.security.SecurityUtils;
import jakarta.persistence.criteria.Predicate;
import org.hibernate.Hibernate;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
public class NotificationService {

    private static final EnumSet<ProjectRole> MANAGER_ROLES = EnumSet.of(
        ProjectRole.OWNER, ProjectRole.PROJECT_MANAGER, ProjectRole.TECH_LEAD
    );

    private final NotificationRepository notificationRepository;
    private final ProjectMemberRepository projectMemberRepository;
    private final TaskRepository taskRepository;
    private final UserRepository userRepository;
    private final NotificationMapper mapper;

    public NotificationService(
            NotificationRepository notificationRepository,
            ProjectMemberRepository projectMemberRepository,
            TaskRepository taskRepository,
            UserRepository userRepository,
            NotificationMapper mapper
    ) {
        this.notificationRepository = notificationRepository;
        this.projectMemberRepository = projectMemberRepository;
        this.taskRepository = taskRepository;
        this.userRepository = userRepository;
        this.mapper = mapper;
    }

    @Transactional(readOnly = true)
    public PagedResponse<NotificationResponse> getNotifications(
            Boolean read,
            NotificationType type,
            Long projectId,
            boolean includeDismissed,
            Pageable pageable
    ) {
        Long currentUserId = SecurityUtils.getCurrentUserId();
        Specification<Notification> spec = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            predicates.add(cb.equal(root.get("user").get("id"), currentUserId));
            if (!includeDismissed) {
                predicates.add(cb.isFalse(root.get("dismissed")));
            }
            if (read != null) {
                predicates.add(cb.equal(root.get("isRead"), read));
            }
            if (type != null) {
                predicates.add(cb.equal(root.get("type"), type));
            }
            if (projectId != null) {
                predicates.add(cb.equal(root.get("project").get("id"), projectId));
            }
            return cb.and(predicates.toArray(Predicate[]::new));
        };

        Page<Notification> page = notificationRepository.findAll(spec, pageable);
        return PagedResponse.from(page, mapper::toResponse);
    }

    @Transactional(readOnly = true)
    public NotificationUnreadCountResponse getUnreadCount() {
        Long currentUserId = SecurityUtils.getCurrentUserId();
        return new NotificationUnreadCountResponse(
            notificationRepository.countByUserIdAndDismissedFalseAndIsReadFalse(currentUserId)
        );
    }

    @Transactional
    public NotificationResponse markAsRead(Long notificationId) {
        Long currentUserId = SecurityUtils.getCurrentUserId();
        Notification notification = notificationRepository.findByIdAndUserId(notificationId, currentUserId)
            .orElseThrow(() -> new ResourceNotFoundException("Notification not found with id: " + notificationId));
        if (!notification.isRead()) {
            notification.setRead(true);
            notification.setReadAt(Instant.now());
            notification = notificationRepository.save(notification);
        }
        return mapper.toResponse(notification);
    }

    @Transactional
    public Map<String, Object> markAllAsRead() {
        Long currentUserId = SecurityUtils.getCurrentUserId();
        int updated = notificationRepository.markAllAsReadByUserId(currentUserId, Instant.now());
        long remainingUnread = notificationRepository.countByUserIdAndDismissedFalseAndIsReadFalse(currentUserId);
        return Map.of("updatedCount", updated, "unreadCount", remainingUnread);
    }

    @Transactional
    public void dismissNotification(Long notificationId) {
        Long currentUserId = SecurityUtils.getCurrentUserId();
        Notification notification = notificationRepository.findByIdAndUserId(notificationId, currentUserId)
            .orElseThrow(() -> new ResourceNotFoundException("Notification not found with id: " + notificationId));
        notification.setDismissed(true);
        notification.setRead(true);
        if (notification.getReadAt() == null) {
            notification.setReadAt(Instant.now());
        }
        notificationRepository.save(notification);
    }

    @Transactional
    public void notifyTaskAssigned(Task task, User actor) {
        if (task == null || task.getAssignee() == null) {
            return;
        }
        User assignee = resolveActiveUser(task.getAssignee());
        if (assignee == null || (actor != null && actor.getId().equals(assignee.getId()))) {
            return;
        }
        String dedupKey = "TASK_ASSIGNED:" + task.getId() + ":USER:" + assignee.getId();
        if (notificationRepository.existsByUserIdAndDedupKeyAndCreatedAtAfter(
                assignee.getId(), dedupKey, Instant.now().minusSeconds(60))) {
            return;
        }
        Project project = task.getProject();
        String actorLabel = actor != null ? actor.getUsername() : "System";
        createNotification(
            assignee,
            project,
            NotificationType.TASK_ASSIGNED,
            NotificationSeverity.INFO,
            "Task assigned: " + task.getTitle(),
            actorLabel + " assigned task '" + task.getTitle() + "' to you in " + project.getProjectKey() + ".",
            "TASK",
            task.getId(),
            "/tasks",
            dedupKey
        );
    }

    @Transactional
    public void notifyTaskUpdated(Task task, User actor, String updateSummary) {
        if (task == null || task.getProject() == null) {
            return;
        }
        Project project = task.getProject();
        Map<Long, User> recipients = new LinkedHashMap<>();
        User assignee = resolveActiveUser(task.getAssignee());
        if (assignee != null) {
            recipients.put(assignee.getId(), assignee);
        }
        User creator = resolveActiveUser(task.getCreatedBy());
        if (creator != null) {
            recipients.putIfAbsent(creator.getId(), creator);
        }
        if (actor != null) {
            recipients.remove(actor.getId());
        }
        if (recipients.isEmpty()) {
            return;
        }
        String cleanSummary = truncate(updateSummary, 700);
        for (User recipient : recipients.values()) {
            String dedupKey = "TASK_UPDATED:" + task.getId() + ":" + cleanSummary.hashCode() + ":USER:" + recipient.getId();
            if (notificationRepository.existsByUserIdAndDedupKeyAndCreatedAtAfter(
                    recipient.getId(), dedupKey, Instant.now().minusSeconds(30))) {
                continue;
            }
            createNotification(
                recipient,
                project,
                NotificationType.TASK_UPDATED,
                NotificationSeverity.INFO,
                "Task updated: " + task.getTitle(),
                cleanSummary,
                "TASK",
                task.getId(),
                "/tasks",
                dedupKey
            );
        }
    }

    @Transactional
    public void notifyPullRequestReviewRequired(PullRequest pr) {
        if (pr == null || pr.getRepository() == null || pr.getRepository().getProject() == null) {
            return;
        }
        if (pr.getState() != PullRequestState.OPEN) {
            return;
        }
        Project project = pr.getRepository().getProject();
        Long prAuthorId = pr.getAuthor() != null ? pr.getAuthor().getId() : null;
        Map<Long, User> recipients = resolveProjectDevelopersAndManagers(project, prAuthorId);
        if (recipients.isEmpty()) {
            return;
        }
        for (User recipient : recipients.values()) {
            String dedupKey = "PR_REVIEW:" + pr.getId() + ":USER:" + recipient.getId();
            if (notificationRepository.existsByUserIdAndDedupKey(recipient.getId(), dedupKey)) {
                continue;
            }
            createNotification(
                recipient,
                project,
                NotificationType.PR_REVIEW_REQUIRED,
                NotificationSeverity.WARNING,
                "PR #" + pr.getPrNumber() + " awaiting review",
                "Pull request '" + pr.getTitle() + "' in " + pr.getRepository().getFullName() + " requires review.",
                "PULL_REQUEST",
                pr.getId(),
                "/repositories/" + pr.getRepository().getId(),
                dedupKey
            );
        }
    }

    @Transactional
    public void notifyQualityGateFailed(Project project, QualityGateStatusResponse gate) {
        if (project == null || gate == null || gate.status() != QualityGateStatus.FAILED) {
            return;
        }
        Map<Long, User> recipients = resolveProjectMembersAndOwner(project, null);
        if (recipients.isEmpty()) {
            return;
        }
        String failedRules = gate.criteria() != null
            ? gate.criteria().stream()
                .filter(c -> c.status() == QualityGateStatus.FAILED)
                .map(c -> c.message() != null && !c.message().isBlank() ? c.message() : c.label())
                .reduce((a, b) -> a + "; " + b)
                .orElse("One or more quality gate thresholds failed")
            : "One or more quality gate thresholds failed";
        LocalDate today = LocalDate.now();

        for (User recipient : recipients.values()) {
            String dedupKey = "QUALITY_GATE_FAILED:" + project.getId() + ":" + today + ":" + failedRules.hashCode() + ":USER:" + recipient.getId();
            if (notificationRepository.existsByUserIdAndDedupKeyAndCreatedAtAfter(
                    recipient.getId(), dedupKey, Instant.now().minusSeconds(300))) {
                continue;
            }
            createNotification(
                recipient,
                project,
                NotificationType.QUALITY_GATE_FAILED,
                NotificationSeverity.CRITICAL,
                "Quality gate failed: " + project.getProjectKey(),
                "Project " + project.getName() + " failed quality gate: " + truncate(failedRules, 700),
                "QUALITY_GATE",
                project.getId(),
                "/quality/settings",
                dedupKey
            );
        }
    }

    @Transactional
    public void notifyProjectUpdate(
            Project project,
            User actor,
            NotificationType type,
            String title,
            String message,
            String entityType,
            Long entityId,
            String actionUrl,
            Collection<User> explicitRecipients
    ) {
        if (project == null) {
            return;
        }
        Map<Long, User> recipients = new LinkedHashMap<>();
        if (explicitRecipients != null && !explicitRecipients.isEmpty()) {
            for (User u : explicitRecipients) {
                if (u != null && u.isActive()) {
                    recipients.put(u.getId(), u);
                }
            }
        } else {
            recipients.putAll(resolveProjectMembersAndOwner(project, actor != null ? actor.getId() : null));
        }
        if (actor != null) {
            recipients.remove(actor.getId());
        }
        for (User recipient : recipients.values()) {
            String dedupKey = type.name() + ":" + entityType + ":" + entityId + ":" + title.hashCode() + ":USER:" + recipient.getId();
            if (notificationRepository.existsByUserIdAndDedupKeyAndCreatedAtAfter(
                    recipient.getId(), dedupKey, Instant.now().minusSeconds(30))) {
                continue;
            }
            createNotification(
                recipient,
                project,
                type,
                NotificationSeverity.INFO,
                truncate(title, 195),
                truncate(message, 990),
                entityType,
                entityId,
                actionUrl,
                dedupKey
            );
        }
    }

    @Transactional
    public int scanAndNotifyOverdueTasks() {
        LocalDate today = LocalDate.now();
        List<Task> overdueTasks = taskRepository.findOverdueTasksWithProject(today);
        if (overdueTasks.isEmpty()) {
            return 0;
        }

        List<Long> projectIds = overdueTasks.stream()
            .map(t -> t.getProject().getId())
            .distinct()
            .toList();
        List<ProjectMember> members = projectMemberRepository.findByProjectIdIn(projectIds);
        Map<Long, List<ProjectMember>> membersByProject = new LinkedHashMap<>();
        for (ProjectMember pm : members) {
            membersByProject.computeIfAbsent(pm.getProject().getId(), k -> new ArrayList<>()).add(pm);
        }

        int createdCount = 0;
        for (Task task : overdueTasks) {
            Project project = task.getProject();
            Map<Long, User> managerRecipients = new LinkedHashMap<>();
            if (project.getOwner() != null && project.getOwner().isActive()) {
                managerRecipients.put(project.getOwner().getId(), project.getOwner());
            }
            for (ProjectMember pm : membersByProject.getOrDefault(project.getId(), List.of())) {
                User u = pm.getUser();
                if (u == null || !u.isActive()) {
                    continue;
                }
                boolean isManager = MANAGER_ROLES.contains(pm.getProjectRole())
                    || u.getRoles().stream().anyMatch(r -> r.getName() == RoleName.PROJECT_MANAGER || r.getName() == RoleName.ADMIN);
                if (isManager) {
                    managerRecipients.put(u.getId(), u);
                }
            }

            for (User manager : managerRecipients.values()) {
                String dedupKey = "TASK_OVERDUE:" + task.getId() + ":USER:" + manager.getId() + ":" + today;
                if (notificationRepository.existsByUserIdAndDedupKey(manager.getId(), dedupKey)) {
                    continue;
                }
                String assigneeName = task.getAssignee() != null ? task.getAssignee().getUsername() : "Unassigned";
                createNotification(
                    manager,
                    project,
                    NotificationType.TASK_OVERDUE,
                    NotificationSeverity.WARNING,
                    "Overdue task in " + project.getProjectKey(),
                    "Task '" + task.getTitle() + "' (assigned to " + assigneeName + ") was due on " + task.getDueDate() + ".",
                    "TASK",
                    task.getId(),
                    "/tasks",
                    dedupKey
                );
                createdCount++;
            }
        }
        return createdCount;
    }

    private Map<Long, User> resolveProjectDevelopersAndManagers(Project project, Long excludeUserId) {
        Map<Long, User> recipients = new LinkedHashMap<>();
        User owner = resolveActiveUser(project.getOwner());
        if (owner != null && !owner.getId().equals(excludeUserId)) {
            recipients.put(owner.getId(), owner);
        }
        List<ProjectMember> members = projectMemberRepository.findByProjectIdIn(List.of(project.getId()));
        for (ProjectMember pm : members) {
            User u = pm.getUser();
            if (u == null || !u.isActive() || u.getId().equals(excludeUserId)) {
                continue;
            }
            if (pm.getProjectRole() == ProjectRole.DEVELOPER
                    || MANAGER_ROLES.contains(pm.getProjectRole())
                    || u.getRoles().stream().anyMatch(r -> r.getName() == RoleName.DEVELOPER || r.getName() == RoleName.PROJECT_MANAGER)) {
                recipients.put(u.getId(), u);
            }
        }
        return recipients;
    }

    private Map<Long, User> resolveProjectMembersAndOwner(Project project, Long excludeUserId) {
        Map<Long, User> recipients = new LinkedHashMap<>();
        User owner = resolveActiveUser(project.getOwner());
        if (owner != null && !owner.getId().equals(excludeUserId)) {
            recipients.put(owner.getId(), owner);
        }
        List<ProjectMember> members = projectMemberRepository.findByProjectIdIn(List.of(project.getId()));
        for (ProjectMember pm : members) {
            User u = pm.getUser();
            if (u != null && u.isActive() && !u.getId().equals(excludeUserId)) {
                recipients.put(u.getId(), u);
            }
        }
        return recipients;
    }

    private User resolveActiveUser(User candidate) {
        if (candidate == null) {
            return null;
        }
        User resolved = Hibernate.isInitialized(candidate)
            ? candidate
            : userRepository.findById(candidate.getId()).orElse(null);
        return (resolved != null && resolved.isActive()) ? resolved : null;
    }

    private void createNotification(
            User user,
            Project project,
            NotificationType type,
            NotificationSeverity severity,
            String title,
            String message,
            String entityType,
            Long entityId,
            String actionUrl,
            String dedupKey
    ) {
        Notification notification = new Notification();
        notification.setUser(user);
        notification.setProject(project);
        notification.setType(type);
        notification.setSeverity(severity);
        notification.setTitle(truncate(title, 195));
        notification.setMessage(truncate(message, 990));
        notification.setEntityType(entityType);
        notification.setEntityId(entityId);
        notification.setActionUrl(actionUrl);
        notification.setDedupKey(truncate(dedupKey, 195));
        notification.setRead(false);
        notification.setDismissed(false);
        notificationRepository.save(notification);
    }

    private String truncate(String val, int maxLen) {
        if (val == null) return "";
        return val.length() <= maxLen ? val : val.substring(0, maxLen);
    }
}
