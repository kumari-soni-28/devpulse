package com.devpulse.service;

import com.devpulse.dto.request.*;
import com.devpulse.dto.response.PagedResponse;
import com.devpulse.dto.response.TaskResponse;
import com.devpulse.entity.Issue;
import com.devpulse.entity.Project;
import com.devpulse.entity.Task;
import com.devpulse.entity.TaskHistory;
import com.devpulse.entity.User;
import com.devpulse.entity.enums.Priority;
import com.devpulse.entity.enums.TaskStatus;
import com.devpulse.exception.BadRequestException;
import com.devpulse.exception.ResourceNotFoundException;
import com.devpulse.mapper.TaskMapper;
import com.devpulse.repository.TaskHistoryRepository;
import com.devpulse.repository.TaskRepository;
import com.devpulse.security.SecurityUtils;
import jakarta.persistence.criteria.Predicate;
import org.springframework.beans.factory.annotation.Autowired;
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

@Service
public class TaskService {

    private final TaskRepository taskRepository;
    private final ProjectService projectService;
    private final IssueService issueService;
    private final UserService userService;
    private final TaskMapper taskMapper;
    private final ActivityLogService activityLogService;
    private final TaskHistoryRepository taskHistoryRepository;
    private final NotificationService notificationService;

    public TaskService(
            TaskRepository taskRepository,
            ProjectService projectService,
            IssueService issueService,
            UserService userService,
            TaskMapper taskMapper,
            ActivityLogService activityLogService
    ) {
        this(taskRepository, projectService, issueService, userService, taskMapper, activityLogService, null, null);
    }

    @Autowired
    public TaskService(
            TaskRepository taskRepository,
            ProjectService projectService,
            IssueService issueService,
            UserService userService,
            TaskMapper taskMapper,
            ActivityLogService activityLogService,
            TaskHistoryRepository taskHistoryRepository,
            NotificationService notificationService
    ) {
        this.taskRepository = taskRepository;
        this.projectService = projectService;
        this.issueService = issueService;
        this.userService = userService;
        this.taskMapper = taskMapper;
        this.activityLogService = activityLogService;
        this.taskHistoryRepository = taskHistoryRepository;
        this.notificationService = notificationService;
    }

    @Transactional
    public TaskResponse createTask(TaskCreateRequest request) {
        Project project = projectService.findProjectOrThrow(request.projectId());
        projectService.verifyProjectContributorAccess(project);
        Issue linkedIssue = resolveProjectIssue(project, request.issueId());
        User creator = userService.findUserOrThrow(SecurityUtils.getCurrentUserId());
        User assignee = request.assigneeId() != null ? userService.findUserOrThrow(request.assigneeId()) : null;

        Task task = new Task();
        task.setProject(project);
        task.setIssue(linkedIssue);
        task.setCreatedBy(creator);
        task.setAssignee(assignee);
        task.setTitle(request.title().trim());
        task.setDescription(request.description());
        task.setStatus(TaskStatus.TODO);
        task.setPriority(request.priority());
        task.setEstimatedHours(request.estimatedHours());
        task.setLoggedHours(0);
        task.setDueDate(request.dueDate());

        Task saved = taskRepository.save(task);
        recordHistory(saved, null, saved.getStatus(), creator, "Task created");
        activityLogService.record(project, creator, "TASK", saved.getId(), "TASK_CREATED",
            "Created task '" + saved.getTitle() + "' in project " + project.getProjectKey(), null);
        if (notificationService != null && saved.getAssignee() != null) {
            notificationService.notifyTaskAssigned(saved, creator);
        }

        return taskMapper.toResponse(saved);
    }

    @Transactional(readOnly = true)
    public PagedResponse<TaskResponse> getTasks(
            Long projectId,
            TaskStatus status,
            Priority priority,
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
                return PagedResponse.from(Page.empty(pageable), taskMapper::toResponse);
            }
        }
        final List<Long> scopedIds = accessibleProjectIds;
        Specification<Task> spec = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (projectId != null) {
                predicates.add(cb.equal(root.get("project").get("id"), projectId));
            } else if (scopedIds != null) {
                predicates.add(root.get("project").get("id").in(scopedIds));
            }
            if (status != null) {
                predicates.add(cb.equal(root.get("status"), status));
            }
            if (priority != null) {
                predicates.add(cb.equal(root.get("priority"), priority));
            }
            if (assigneeId != null) {
                predicates.add(cb.equal(root.get("assignee").get("id"), assigneeId));
            }
            if (Boolean.TRUE.equals(overdue)) {
                predicates.add(cb.lessThan(root.get("dueDate"), LocalDate.now()));
                predicates.add(cb.notEqual(root.get("status"), TaskStatus.DONE));
            }
            if (StringUtils.hasText(search)) {
                String pattern = "%" + search.trim().toLowerCase() + "%";
                predicates.add(cb.or(
                    cb.like(cb.lower(root.get("title")), pattern),
                    cb.like(cb.lower(root.get("description")), pattern)
                ));
            }
            return cb.and(predicates.toArray(Predicate[]::new));
        };

        Page<Task> page = taskRepository.findAll(spec, pageable);
        return PagedResponse.from(page, taskMapper::toResponse);
    }

    @Transactional(readOnly = true)
    public PagedResponse<TaskResponse> getOverdueTasks(Pageable pageable) {
        List<Long> accessibleIds = projectService.getAccessibleProjectIdsForCurrentUser();
        Page<Task> page;
        if (accessibleIds == null) {
            page = taskRepository.findByDueDateBeforeAndStatusNot(LocalDate.now(), TaskStatus.DONE, pageable);
        } else if (accessibleIds.isEmpty()) {
            page = Page.empty(pageable);
        } else {
            page = taskRepository.findByProjectIdInAndDueDateBeforeAndStatusNot(
                accessibleIds, LocalDate.now(), TaskStatus.DONE, pageable
            );
        }
        return PagedResponse.from(page, taskMapper::toResponse);
    }

    @Transactional(readOnly = true)
    public TaskResponse getTaskById(Long id) {
        Task task = findTaskOrThrow(id);
        projectService.verifyProjectMemberAccess(task.getProject());
        return taskMapper.toResponse(task);
    }

    @Transactional
    public TaskResponse updateTask(Long id, TaskUpdateRequest request) {
        Task task = findTaskOrThrow(id);
        projectService.verifyProjectContributorAccess(task.getProject());
        User actor = userService.findUserOrThrow(SecurityUtils.getCurrentUserId());
        TaskStatus previousStatus = task.getStatus();
        Long previousAssigneeId = task.getAssignee() != null ? task.getAssignee().getId() : null;

        task.setIssue(resolveProjectIssue(task.getProject(), request.issueId()));
        task.setAssignee(request.assigneeId() != null ? userService.findUserOrThrow(request.assigneeId()) : null);
        task.setTitle(request.title().trim());
        task.setDescription(request.description());
        task.setPriority(request.priority());
        task.setEstimatedHours(request.estimatedHours());
        if (request.loggedHours() != null) {
            task.setLoggedHours(request.loggedHours());
        }
        task.setDueDate(request.dueDate());
        applyStatusTransition(task, request.status());

        Task updated = taskRepository.save(task);
        if (previousStatus != updated.getStatus()) {
            recordHistory(updated, previousStatus, updated.getStatus(), actor, "Task updated");
        }
        activityLogService.record(updated.getProject(), actor, "TASK", updated.getId(), "TASK_UPDATED",
            "Updated task '" + updated.getTitle() + "'", null);
        if (notificationService != null) {
            Long newAssigneeId = updated.getAssignee() != null ? updated.getAssignee().getId() : null;
            if (newAssigneeId != null && !newAssigneeId.equals(previousAssigneeId)) {
                notificationService.notifyTaskAssigned(updated, actor);
            } else {
                notificationService.notifyTaskUpdated(
                    updated,
                    actor,
                    actor.getUsername() + " updated task '" + updated.getTitle() + "' (status: " + updated.getStatus() + ")."
                );
            }
        }

        return taskMapper.toResponse(updated);
    }

    @Transactional
    public TaskResponse assignTask(Long id, TaskAssignRequest request) {
        Task task = findTaskOrThrow(id);
        projectService.verifyProjectContributorAccess(task.getProject());
        User assignee = userService.findUserOrThrow(request.assigneeId());
        User actor = userService.findUserOrThrow(SecurityUtils.getCurrentUserId());

        task.setAssignee(assignee);
        Task updated = taskRepository.save(task);
        activityLogService.record(updated.getProject(), actor, "TASK", updated.getId(), "TASK_ASSIGNED",
            "Assigned task '" + updated.getTitle() + "' to " + assignee.getUsername(), null);
        if (notificationService != null) {
            notificationService.notifyTaskAssigned(updated, actor);
        }

        return taskMapper.toResponse(updated);
    }

    @Transactional
    public TaskResponse updateTaskStatus(Long id, TaskStatusUpdateRequest request) {
        Task task = findTaskOrThrow(id);
        projectService.verifyProjectContributorAccess(task.getProject());
        User actor = userService.findUserOrThrow(SecurityUtils.getCurrentUserId());
        TaskStatus previous = task.getStatus();

        applyStatusTransition(task, request.status());
        if (request.loggedHours() != null) {
            task.setLoggedHours(request.loggedHours());
        }

        Task updated = taskRepository.save(task);
        if (previous != updated.getStatus()) {
            recordHistory(updated, previous, updated.getStatus(), actor, "Status transitioned to " + updated.getStatus());
        }
        activityLogService.record(updated.getProject(), actor, "TASK", updated.getId(), "TASK_STATUS_CHANGED",
            "Changed task '" + updated.getTitle() + "' status from " + previous + " to " + updated.getStatus(), null);
        if (notificationService != null) {
            notificationService.notifyTaskUpdated(
                updated,
                actor,
                actor.getUsername() + " moved task '" + updated.getTitle() + "' from " + previous + " to " + updated.getStatus() + "."
            );
        }

        return taskMapper.toResponse(updated);
    }

    @Transactional
    public TaskResponse updateTaskDeadline(Long id, TaskDeadlineUpdateRequest request) {
        Task task = findTaskOrThrow(id);
        projectService.verifyProjectContributorAccess(task.getProject());
        User actor = userService.findUserOrThrow(SecurityUtils.getCurrentUserId());

        task.setDueDate(request.dueDate());
        Task updated = taskRepository.save(task);

        activityLogService.record(updated.getProject(), actor, "TASK", updated.getId(), "TASK_DEADLINE_UPDATED",
            "Updated deadline for task '" + updated.getTitle() + "' to " + request.dueDate(), null);
        if (notificationService != null) {
            notificationService.notifyTaskUpdated(
                updated,
                actor,
                actor.getUsername() + " updated deadline for task '" + updated.getTitle() + "' to " + request.dueDate() + "."
            );
        }

        return taskMapper.toResponse(updated);
    }

    @Transactional
    public void deleteTask(Long id) {
        Task task = findTaskOrThrow(id);
        projectService.verifyProjectContributorAccess(task.getProject());
        Project project = task.getProject();
        String title = task.getTitle();
        taskRepository.delete(task);

        User actor = userService.findUserOrThrow(SecurityUtils.getCurrentUserId());
        activityLogService.record(project, actor, "TASK", id, "TASK_DELETED",
            "Deleted task '" + title + "'", null);
    }

    public Task findTaskOrThrow(Long id) {
        return taskRepository.findById(id)
            .orElseThrow(() -> new ResourceNotFoundException("Task not found with id: " + id));
    }

    private Issue resolveProjectIssue(Project project, Long issueId) {
        if (issueId == null) {
            return null;
        }
        Issue issue = issueService.findIssueOrThrow(issueId);
        if (!issue.getProject().getId().equals(project.getId())) {
            throw new BadRequestException("Linked issue does not belong to project " + project.getProjectKey());
        }
        return issue;
    }

    private void applyStatusTransition(Task task, TaskStatus newStatus) {
        task.setStatus(newStatus);
        if (newStatus == TaskStatus.DONE) {
            if (task.getCompletedAt() == null) {
                task.setCompletedAt(Instant.now());
            }
        } else {
            task.setCompletedAt(null);
        }
    }

    private void recordHistory(Task task, TaskStatus fromStatus, TaskStatus toStatus, User actor, String notes) {
        if (taskHistoryRepository == null) {
            return;
        }
        TaskHistory history = new TaskHistory();
        history.setTask(task);
        history.setSprint(task.getSprint());
        history.setChangedBy(actor);
        history.setFromStatus(fromStatus);
        history.setToStatus(toStatus);
        history.setNotes(notes);
        history.setRecordedAt(Instant.now());
        taskHistoryRepository.save(history);
    }
}
