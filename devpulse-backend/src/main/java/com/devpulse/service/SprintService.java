package com.devpulse.service;

import com.devpulse.dto.request.*;
import com.devpulse.dto.response.*;
import com.devpulse.entity.*;
import com.devpulse.entity.enums.IssueStatus;
import com.devpulse.entity.enums.NotificationType;
import com.devpulse.entity.enums.SprintStatus;
import com.devpulse.entity.enums.TaskStatus;
import com.devpulse.exception.BadRequestException;
import com.devpulse.exception.ResourceNotFoundException;
import com.devpulse.mapper.IssueMapper;
import com.devpulse.mapper.TaskMapper;
import com.devpulse.repository.IssueRepository;
import com.devpulse.repository.SprintRepository;
import com.devpulse.repository.TaskHistoryRepository;
import com.devpulse.repository.TaskRepository;
import com.devpulse.security.SecurityUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.*;

@Service
public class SprintService {

    private static final int MAX_BURNDOWN_DAYS = 90;

    private final SprintRepository sprintRepository;
    private final TaskRepository taskRepository;
    private final TaskHistoryRepository taskHistoryRepository;
    private final IssueRepository issueRepository;
    private final ProjectService projectService;
    private final UserService userService;
    private final TaskMapper taskMapper;
    private final IssueMapper issueMapper;
    private final ActivityLogService activityLogService;
    private final NotificationService notificationService;

    public SprintService(
            SprintRepository sprintRepository,
            TaskRepository taskRepository,
            TaskHistoryRepository taskHistoryRepository,
            IssueRepository issueRepository,
            ProjectService projectService,
            UserService userService,
            TaskMapper taskMapper,
            IssueMapper issueMapper,
            ActivityLogService activityLogService,
            NotificationService notificationService
    ) {
        this.sprintRepository = sprintRepository;
        this.taskRepository = taskRepository;
        this.taskHistoryRepository = taskHistoryRepository;
        this.issueRepository = issueRepository;
        this.projectService = projectService;
        this.userService = userService;
        this.taskMapper = taskMapper;
        this.issueMapper = issueMapper;
        this.activityLogService = activityLogService;
        this.notificationService = notificationService;
    }

    @Transactional
    public SprintResponse createSprint(SprintRequest request) {
        Project project = projectService.findProjectOrThrow(request.projectId());
        projectService.verifyProjectManagementAccess(project);
        validateDates(request.startDate(), request.endDate());

        SprintStatus initialStatus = request.status() != null ? request.status() : SprintStatus.PLANNED;
        if (initialStatus == SprintStatus.ACTIVE
                && sprintRepository.existsByProjectIdAndStatus(project.getId(), SprintStatus.ACTIVE)) {
            throw new BadRequestException("Project " + project.getProjectKey() + " already has an active sprint");
        }

        User actor = userService.findUserOrThrow(SecurityUtils.getCurrentUserId());
        Sprint sprint = new Sprint();
        sprint.setProject(project);
        sprint.setName(request.name().trim());
        sprint.setGoal(request.goal() != null ? request.goal().trim() : null);
        sprint.setStatus(initialStatus);
        sprint.setStartDate(request.startDate());
        sprint.setEndDate(request.endDate());
        sprint.setCreatedBy(actor);
        if (initialStatus == SprintStatus.ACTIVE) {
            sprint.setStartedAt(Instant.now());
        } else if (initialStatus == SprintStatus.COMPLETED) {
            sprint.setCompletedAt(Instant.now());
        }

        Sprint saved = sprintRepository.save(sprint);
        activityLogService.record(project, actor, "SPRINT", saved.getId(), "SPRINT_CREATED",
            "Created sprint '" + saved.getName() + "' (" + saved.getStartDate() + " to " + saved.getEndDate() + ")", null);

        if (saved.getStatus() == SprintStatus.ACTIVE && notificationService != null) {
            notifySprintEvent(saved, actor, "Sprint started: " + saved.getName(),
                actor.getUsername() + " started sprint '" + saved.getName() + "' in " + project.getProjectKey() + ".");
        }
        return toSprintResponse(saved, List.of());
    }

    @Transactional(readOnly = true)
    public List<SprintResponse> getSprints(Long projectId, SprintStatus status) {
        List<Sprint> sprints;
        if (projectId != null) {
            Project project = projectService.findProjectOrThrow(projectId);
            projectService.verifyProjectMemberAccess(project);
            sprints = sprintRepository.findByProjectIdOrderByStartDateDescIdDesc(projectId);
        } else {
            List<Long> accessibleIds = projectService.getAccessibleProjectIdsForCurrentUser();
            if (accessibleIds == null) {
                sprints = sprintRepository.findAllWithProjectOrderByStartDateDesc();
            } else if (accessibleIds.isEmpty()) {
                return List.of();
            } else {
                sprints = sprintRepository.findByProjectIdInOrderByStartDateDescIdDesc(accessibleIds);
            }
        }

        if (status != null) {
            sprints = sprints.stream().filter(s -> s.getStatus() == status).toList();
        }
        if (sprints.isEmpty()) {
            return List.of();
        }

        List<Long> projectIds = sprints.stream().map(s -> s.getProject().getId()).distinct().toList();
        List<Task> projectTasks = taskRepository.findAllByProjectIdInWithRelations(projectIds);
        Map<Long, List<Task>> tasksBySprint = new LinkedHashMap<>();
        for (Task task : projectTasks) {
            if (task.getSprint() != null) {
                tasksBySprint.computeIfAbsent(task.getSprint().getId(), k -> new ArrayList<>()).add(task);
            }
        }

        return sprints.stream()
            .map(s -> toSprintResponse(s, tasksBySprint.getOrDefault(s.getId(), List.of())))
            .toList();
    }

    @Transactional(readOnly = true)
    public SprintResponse getSprintById(Long id) {
        Sprint sprint = findSprintOrThrow(id);
        projectService.verifyProjectMemberAccess(sprint.getProject());
        List<Task> sprintTasks = taskRepository.findBySprintIdOrderByCreatedAtDesc(sprint.getId());
        return toSprintResponse(sprint, sprintTasks);
    }

    @Transactional(readOnly = true)
    public SprintBoardResponse getSprintBoard(Long id) {
        Sprint sprint = findSprintOrThrow(id);
        Project project = sprint.getProject();
        projectService.verifyProjectMemberAccess(project);

        List<Task> sprintTasks = taskRepository.findBySprintIdOrderByCreatedAtDesc(sprint.getId());
        List<Task> backlogTasks = taskRepository.findByProjectIdAndSprintIsNullOrderByCreatedAtDesc(project.getId());
        List<Issue> projectIssues = issueRepository.findByProjectIdWithRelations(project.getId());

        Set<Long> issueIdsInSprint = new HashSet<>();
        for (Task t : sprintTasks) {
            if (t.getIssue() != null) {
                issueIdsInSprint.add(t.getIssue().getId());
            }
        }

        SprintBurndownResponse burndown = buildBurndown(sprint, sprintTasks);
        return new SprintBoardResponse(
            toSprintResponse(sprint, sprintTasks),
            sprintTasks.stream().map(taskMapper::toResponse).toList(),
            backlogTasks.stream().map(taskMapper::toResponse).toList(),
            projectIssues.stream()
                .filter(issue -> !issueIdsInSprint.contains(issue.getId()))
                .map(issueMapper::toResponse)
                .toList(),
            burndown
        );
    }

    @Transactional(readOnly = true)
    public List<TaskResponse> getProjectBacklog(Long projectId) {
        Project project = projectService.findProjectOrThrow(projectId);
        projectService.verifyProjectMemberAccess(project);
        return taskRepository.findByProjectIdAndSprintIsNullOrderByCreatedAtDesc(projectId).stream()
            .map(taskMapper::toResponse)
            .toList();
    }

    @Transactional(readOnly = true)
    public SprintBurndownResponse getSprintBurndown(Long id) {
        Sprint sprint = findSprintOrThrow(id);
        projectService.verifyProjectMemberAccess(sprint.getProject());
        List<Task> sprintTasks = taskRepository.findBySprintIdOrderByCreatedAtDesc(sprint.getId());
        return buildBurndown(sprint, sprintTasks);
    }

    @Transactional
    public SprintResponse updateSprint(Long id, SprintUpdateRequest request) {
        Sprint sprint = findSprintOrThrow(id);
        Project project = sprint.getProject();
        projectService.verifyProjectManagementAccess(project);
        validateDates(request.startDate(), request.endDate());

        SprintStatus targetStatus = request.status() != null ? request.status() : sprint.getStatus();
        if (targetStatus == SprintStatus.ACTIVE
                && sprintRepository.existsByProjectIdAndStatusAndIdNot(project.getId(), SprintStatus.ACTIVE, sprint.getId())) {
            throw new BadRequestException("Project " + project.getProjectKey() + " already has another active sprint");
        }

        SprintStatus previousStatus = sprint.getStatus();
        sprint.setName(request.name().trim());
        sprint.setGoal(request.goal() != null ? request.goal().trim() : null);
        sprint.setStartDate(request.startDate());
        sprint.setEndDate(request.endDate());
        applySprintStatus(sprint, targetStatus);

        Sprint updated = sprintRepository.save(sprint);
        User actor = userService.findUserOrThrow(SecurityUtils.getCurrentUserId());
        activityLogService.record(project, actor, "SPRINT", updated.getId(), "SPRINT_UPDATED",
            "Updated sprint '" + updated.getName() + "'", null);

        if (previousStatus != updated.getStatus() && notificationService != null) {
            notifySprintEvent(updated, actor, "Sprint " + updated.getStatus().name().toLowerCase() + ": " + updated.getName(),
                actor.getUsername() + " changed sprint '" + updated.getName() + "' to " + updated.getStatus() + ".");
        }
        List<Task> sprintTasks = taskRepository.findBySprintIdOrderByCreatedAtDesc(updated.getId());
        return toSprintResponse(updated, sprintTasks);
    }

    @Transactional
    public SprintResponse updateSprintStatus(Long id, SprintStatusUpdateRequest request) {
        Sprint sprint = findSprintOrThrow(id);
        Project project = sprint.getProject();
        projectService.verifyProjectManagementAccess(project);

        SprintStatus next = request.status();
        SprintStatus current = sprint.getStatus();
        if (current == SprintStatus.COMPLETED && next == SprintStatus.PLANNED) {
            throw new BadRequestException("Completed sprints cannot move directly back to PLANNED");
        }
        if (next == SprintStatus.ACTIVE
                && sprintRepository.existsByProjectIdAndStatusAndIdNot(project.getId(), SprintStatus.ACTIVE, sprint.getId())) {
            throw new BadRequestException("Project " + project.getProjectKey() + " already has an active sprint");
        }

        applySprintStatus(sprint, next);
        Sprint updated = sprintRepository.save(sprint);
        User actor = userService.findUserOrThrow(SecurityUtils.getCurrentUserId());

        activityLogService.record(project, actor, "SPRINT", updated.getId(), "SPRINT_STATUS_CHANGED",
            "Transitioned sprint '" + updated.getName() + "' from " + current + " to " + next, null);
        if (current != next && notificationService != null) {
            notifySprintEvent(updated, actor, "Sprint " + next.name().toLowerCase() + ": " + updated.getName(),
                actor.getUsername() + " moved sprint '" + updated.getName() + "' to " + next + ".");
        }

        List<Task> sprintTasks = taskRepository.findBySprintIdOrderByCreatedAtDesc(updated.getId());
        return toSprintResponse(updated, sprintTasks);
    }

    @Transactional
    public SprintResponse assignItemsToSprint(Long sprintId, SprintTaskAssignRequest request) {
        Sprint sprint = findSprintOrThrow(sprintId);
        Project project = sprint.getProject();
        projectService.verifyProjectManagementAccess(project);
        User actor = userService.findUserOrThrow(SecurityUtils.getCurrentUserId());

        List<Long> taskIds = request.taskIds() != null ? request.taskIds() : List.of();
        List<Long> issueIds = request.issueIds() != null ? request.issueIds() : List.of();
        if (taskIds.isEmpty() && issueIds.isEmpty()) {
            throw new BadRequestException("Provide at least one taskId or issueId to assign to the sprint");
        }

        for (Long taskId : taskIds) {
            Task task = taskRepository.findById(taskId)
                .orElseThrow(() -> new ResourceNotFoundException("Task not found with id: " + taskId));
            if (!task.getProject().getId().equals(project.getId())) {
                throw new BadRequestException("Task " + taskId + " does not belong to project " + project.getProjectKey());
            }
            task.setSprint(sprint);
            Task savedTask = taskRepository.save(task);
            recordTaskHistory(savedTask, savedTask.getStatus(), savedTask.getStatus(), actor,
                "Assigned to sprint '" + sprint.getName() + "'");
        }

        if (!issueIds.isEmpty()) {
            List<Task> existingProjectTasks = taskRepository.findAllByProjectIdInWithRelations(List.of(project.getId()));
            for (Long issueId : issueIds) {
                Issue issue = issueRepository.findById(issueId)
                    .orElseThrow(() -> new ResourceNotFoundException("Issue not found with id: " + issueId));
                if (!issue.getProject().getId().equals(project.getId())) {
                    throw new BadRequestException("Issue " + issueId + " does not belong to project " + project.getProjectKey());
                }
                List<Task> linkedTasks = existingProjectTasks.stream()
                    .filter(t -> t.getIssue() != null && t.getIssue().getId().equals(issueId))
                    .toList();
                if (!linkedTasks.isEmpty()) {
                    for (Task linked : linkedTasks) {
                        linked.setSprint(sprint);
                        Task savedLinked = taskRepository.save(linked);
                        recordTaskHistory(savedLinked, savedLinked.getStatus(), savedLinked.getStatus(), actor,
                            "Assigned issue task to sprint '" + sprint.getName() + "'");
                    }
                } else {
                    Task createdTask = new Task();
                    createdTask.setProject(project);
                    createdTask.setIssue(issue);
                    createdTask.setSprint(sprint);
                    createdTask.setCreatedBy(actor);
                    createdTask.setAssignee(issue.getAssignee());
                    createdTask.setTitle("[" + issue.getIssueKey() + "] " + issue.getTitle());
                    createdTask.setDescription(issue.getDescription());
                    TaskStatus mappedStatus = mapIssueStatus(issue.getStatus());
                    createdTask.setStatus(mappedStatus);
                    createdTask.setPriority(issue.getPriority());
                    createdTask.setEstimatedHours(4);
                    createdTask.setLoggedHours(0);
                    createdTask.setDueDate(issue.getDueDate() != null ? issue.getDueDate() : sprint.getEndDate());
                    if (mappedStatus == TaskStatus.DONE) {
                        createdTask.setCompletedAt(issue.getResolvedAt() != null ? issue.getResolvedAt() : Instant.now());
                    }
                    Task savedCreated = taskRepository.save(createdTask);
                    recordTaskHistory(savedCreated, null, mappedStatus, actor,
                        "Created from issue " + issue.getIssueKey() + " in sprint '" + sprint.getName() + "'");
                    if (notificationService != null && savedCreated.getAssignee() != null) {
                        notificationService.notifyTaskAssigned(savedCreated, actor);
                    }
                }
            }
        }

        activityLogService.record(project, actor, "SPRINT", sprint.getId(), "SPRINT_ITEMS_ASSIGNED",
            "Assigned " + taskIds.size() + " task(s) and " + issueIds.size() + " issue(s) to sprint '" + sprint.getName() + "'",
            null);

        List<Task> sprintTasks = taskRepository.findBySprintIdOrderByCreatedAtDesc(sprint.getId());
        return toSprintResponse(sprint, sprintTasks);
    }

    @Transactional
    public TaskResponse moveTaskBetweenSprintsOrBacklog(Long taskId, SprintTaskMoveRequest request) {
        Task task = taskRepository.findById(taskId)
            .orElseThrow(() -> new ResourceNotFoundException("Task not found with id: " + taskId));
        Project project = task.getProject();
        projectService.verifyProjectManagementAccess(project);
        User actor = userService.findUserOrThrow(SecurityUtils.getCurrentUserId());

        Sprint targetSprint = null;
        if (request != null && request.targetSprintId() != null) {
            targetSprint = findSprintOrThrow(request.targetSprintId());
            if (!targetSprint.getProject().getId().equals(project.getId())) {
                throw new BadRequestException("Target sprint does not belong to project " + project.getProjectKey());
            }
        }

        task.setSprint(targetSprint);
        Task saved = taskRepository.save(task);
        String moveNote = targetSprint != null
            ? "Moved to sprint '" + targetSprint.getName() + "'"
            : "Moved back to project backlog";
        recordTaskHistory(saved, saved.getStatus(), saved.getStatus(), actor, moveNote);

        activityLogService.record(project, actor, "TASK", saved.getId(), "TASK_SPRINT_MOVED",
            "Task '" + saved.getTitle() + "': " + moveNote, null);

        return taskMapper.toResponse(saved);
    }

    @Transactional
    public void deleteSprint(Long id) {
        Sprint sprint = findSprintOrThrow(id);
        Project project = sprint.getProject();
        projectService.verifyProjectManagementAccess(project);
        User actor = userService.findUserOrThrow(SecurityUtils.getCurrentUserId());

        List<Task> sprintTasks = taskRepository.findBySprintIdOrderByCreatedAtDesc(sprint.getId());
        for (Task t : sprintTasks) {
            t.setSprint(null);
        }
        if (!sprintTasks.isEmpty()) {
            taskRepository.saveAll(sprintTasks);
        }

        String sprintName = sprint.getName();
        sprintRepository.delete(sprint);
        activityLogService.record(project, actor, "SPRINT", id, "SPRINT_DELETED",
            "Deleted sprint '" + sprintName + "'", null);
    }

    public Sprint findSprintOrThrow(Long id) {
        return sprintRepository.findByIdWithProject(id)
            .orElseThrow(() -> new ResourceNotFoundException("Sprint not found with id: " + id));
    }

    private void validateDates(LocalDate startDate, LocalDate endDate) {
        if (startDate == null || endDate == null) {
            throw new BadRequestException("Start date and end date are required");
        }
        if (endDate.isBefore(startDate)) {
            throw new BadRequestException("Sprint end date cannot be before start date");
        }
        long spanDays = ChronoUnit.DAYS.between(startDate, endDate);
        if (spanDays > MAX_BURNDOWN_DAYS) {
            throw new BadRequestException("Sprint duration cannot exceed " + MAX_BURNDOWN_DAYS + " days");
        }
    }

    private void applySprintStatus(Sprint sprint, SprintStatus status) {
        sprint.setStatus(status);
        if (status == SprintStatus.ACTIVE && sprint.getStartedAt() == null) {
            sprint.setStartedAt(Instant.now());
        } else if (status == SprintStatus.COMPLETED && sprint.getCompletedAt() == null) {
            sprint.setCompletedAt(Instant.now());
        }
    }

    private SprintResponse toSprintResponse(Sprint sprint, List<Task> sprintTasks) {
        long todo = 0, inProgress = 0, blocked = 0, inReview = 0, done = 0;
        long totalEst = 0, doneEst = 0;
        for (Task t : sprintTasks) {
            int est = t.getEstimatedHours() != null ? t.getEstimatedHours() : 0;
            totalEst += est;
            switch (t.getStatus()) {
                case TODO -> todo++;
                case IN_PROGRESS -> inProgress++;
                case BLOCKED -> blocked++;
                case IN_REVIEW -> inReview++;
                case DONE -> {
                    done++;
                    doneEst += est;
                }
            }
        }
        long total = sprintTasks.size();
        long remaining = Math.max(0L, total - done);
        long remainingEst = Math.max(0L, totalEst - doneEst);
        double pct = total == 0 ? 0.0 : Math.round((done * 10000.0) / total) / 100.0;

        return new SprintResponse(
            sprint.getId(),
            sprint.getProject().getId(),
            sprint.getProject().getProjectKey(),
            sprint.getProject().getName(),
            sprint.getName(),
            sprint.getGoal(),
            sprint.getStatus(),
            sprint.getStartDate(),
            sprint.getEndDate(),
            sprint.getStartedAt(),
            sprint.getCompletedAt(),
            sprint.getCreatedBy() != null ? sprint.getCreatedBy().getId() : null,
            sprint.getCreatedBy() != null ? sprint.getCreatedBy().getUsername() : null,
            total,
            done,
            remaining,
            todo,
            inProgress,
            blocked,
            inReview,
            totalEst,
            doneEst,
            remainingEst,
            pct,
            sprint.getCreatedAt(),
            sprint.getUpdatedAt()
        );
    }

    private SprintBurndownResponse buildBurndown(Sprint sprint, List<Task> sprintTasks) {
        LocalDate start = sprint.getStartDate();
        LocalDate end = sprint.getEndDate();
        long totalDays = Math.max(0L, ChronoUnit.DAYS.between(start, end));

        long totalTasks = sprintTasks.size();
        long totalHours = sprintTasks.stream()
            .mapToLong(t -> t.getEstimatedHours() != null ? t.getEstimatedHours() : 0)
            .sum();

        List<Long> taskIds = sprintTasks.stream().map(Task::getId).toList();
        Map<Long, List<TaskHistory>> historiesByTask = new LinkedHashMap<>();
        if (!taskIds.isEmpty()) {
            for (TaskHistory h : taskHistoryRepository.findByTaskIdInOrderByRecordedAtAscIdAsc(taskIds)) {
                historiesByTask.computeIfAbsent(h.getTask().getId(), k -> new ArrayList<>()).add(h);
            }
        }

        ZoneId zone = ZoneId.systemDefault();
        LocalDate today = LocalDate.now(zone);
        List<SprintBurndownResponse.BurndownPoint> points = new ArrayList<>();

        long previousRemainingTasks = totalTasks;
        for (long idx = 0; idx <= totalDays; idx++) {
            LocalDate day = start.plusDays(idx);
            double ratio = totalDays == 0 ? 0.0 : Math.max(0.0, 1.0 - ((double) idx / totalDays));
            double idealTasks = Math.round(totalTasks * ratio * 100.0) / 100.0;
            double idealHours = Math.round(totalHours * ratio * 100.0) / 100.0;

            Integer actualTasks = null;
            Integer actualHours = null;
            long completedOnDay = 0L;

            if (!day.isAfter(today)) {
                Instant dayEnd = day.plusDays(1).atStartOfDay(zone).toInstant().minusMillis(1);
                int remainingCount = 0;
                int remainingHrs = 0;

                for (Task t : sprintTasks) {
                    TaskStatus statusAtDayEnd = resolveStatusAt(t, historiesByTask.getOrDefault(t.getId(), List.of()), dayEnd);
                    if (statusAtDayEnd != TaskStatus.DONE) {
                        remainingCount++;
                        remainingHrs += t.getEstimatedHours() != null ? t.getEstimatedHours() : 0;
                    }
                }
                actualTasks = remainingCount;
                actualHours = remainingHrs;
                completedOnDay = Math.max(0L, previousRemainingTasks - remainingCount);
                previousRemainingTasks = remainingCount;
            }

            points.add(new SprintBurndownResponse.BurndownPoint(
                day, idealTasks, actualTasks, idealHours, actualHours, completedOnDay
            ));
        }

        long completedTasks = sprintTasks.stream().filter(t -> t.getStatus() == TaskStatus.DONE).count();
        long remainingTasks = Math.max(0L, totalTasks - completedTasks);
        long completedHours = sprintTasks.stream()
            .filter(t -> t.getStatus() == TaskStatus.DONE)
            .mapToLong(t -> t.getEstimatedHours() != null ? t.getEstimatedHours() : 0)
            .sum();
        long remainingHours = Math.max(0L, totalHours - completedHours);
        double completionPct = totalTasks == 0 ? 0.0 : Math.round((completedTasks * 10000.0) / totalTasks) / 100.0;

        return new SprintBurndownResponse(
            sprint.getId(),
            sprint.getName(),
            sprint.getStatus(),
            start,
            end,
            totalTasks,
            completedTasks,
            remainingTasks,
            totalHours,
            remainingHours,
            completionPct,
            points
        );
    }

    private TaskStatus resolveStatusAt(Task task, List<TaskHistory> histories, Instant dayEnd) {
        TaskHistory latestBeforeEnd = null;
        for (TaskHistory h : histories) {
            if (!h.getRecordedAt().isAfter(dayEnd)) {
                latestBeforeEnd = h;
            } else {
                break;
            }
        }
        if (latestBeforeEnd != null) {
            return latestBeforeEnd.getToStatus();
        }
        if (task.getCompletedAt() != null && !task.getCompletedAt().isAfter(dayEnd)) {
            return TaskStatus.DONE;
        }
        if (!histories.isEmpty() && histories.get(0).getFromStatus() != null) {
            return histories.get(0).getFromStatus();
        }
        return task.getStatus() == TaskStatus.DONE ? TaskStatus.TODO : task.getStatus();
    }

    private TaskStatus mapIssueStatus(IssueStatus status) {
        if (status == null) return TaskStatus.TODO;
        return switch (status) {
            case IN_PROGRESS -> TaskStatus.IN_PROGRESS;
            case IN_REVIEW -> TaskStatus.IN_REVIEW;
            case RESOLVED, CLOSED -> TaskStatus.DONE;
            default -> TaskStatus.TODO;
        };
    }

    private void recordTaskHistory(Task task, TaskStatus fromStatus, TaskStatus toStatus, User actor, String notes) {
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

    private void notifySprintEvent(Sprint sprint, User actor, String title, String message) {
        notificationService.notifyProjectUpdate(
            sprint.getProject(),
            actor,
            NotificationType.SPRINT_UPDATE,
            title,
            message,
            "SPRINT",
            sprint.getId(),
            "/sprints",
            null
        );
    }
}
