package com.devpulse.service;

import com.devpulse.config.AppProperties;
import com.devpulse.dto.response.TeamWorkloadSummaryResponse;
import com.devpulse.entity.Project;
import com.devpulse.entity.ProjectMember;
import com.devpulse.entity.Task;
import com.devpulse.entity.User;
import com.devpulse.entity.enums.ProjectRole;
import com.devpulse.entity.enums.RoleName;
import com.devpulse.entity.enums.TaskStatus;
import com.devpulse.entity.enums.WorkloadLevel;
import com.devpulse.exception.BadRequestException;
import com.devpulse.repository.ProjectMemberRepository;
import com.devpulse.repository.ProjectRepository;
import com.devpulse.repository.TaskRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.*;

@Service
public class WorkloadService {

    private final ProjectRepository projectRepository;
    private final ProjectMemberRepository projectMemberRepository;
    private final TaskRepository taskRepository;
    private final ProjectService projectService;
    private final AppProperties appProperties;

    public WorkloadService(
            ProjectRepository projectRepository,
            ProjectMemberRepository projectMemberRepository,
            TaskRepository taskRepository,
            ProjectService projectService,
            AppProperties appProperties
    ) {
        this.projectRepository = projectRepository;
        this.projectMemberRepository = projectMemberRepository;
        this.taskRepository = taskRepository;
        this.projectService = projectService;
        this.appProperties = appProperties;
    }

    @Transactional(readOnly = true)
    public TeamWorkloadSummaryResponse getWorkloadSummary(
            Long projectId,
            Long memberId,
            TaskStatus taskStatus,
            Integer overloadThresholdOverride,
            Integer underutilizedThresholdOverride
    ) {
        int overloadThreshold = resolveThreshold(
            overloadThresholdOverride,
            appProperties.getWorkload().getOverloadThreshold(),
            "overloadThreshold"
        );
        int underutilizedThreshold = resolveThreshold(
            underutilizedThresholdOverride,
            Math.min(appProperties.getWorkload().getUnderutilizedThreshold(), Math.max(0, overloadThreshold - 1)),
            "underutilizedThreshold"
        );
        if (underutilizedThreshold >= overloadThreshold) {
            throw new BadRequestException("underutilizedThreshold must be less than overloadThreshold");
        }

        List<Project> scopedProjects = resolveScopedProjects(projectId);
        if (scopedProjects.isEmpty()) {
            return emptySummary(overloadThreshold, underutilizedThreshold);
        }

        List<Long> projectIds = scopedProjects.stream().map(Project::getId).toList();
        List<ProjectMember> projectMembers = projectMemberRepository.findByProjectIdIn(projectIds);
        List<Task> allTasks = taskRepository.findAllByProjectIdInWithRelations(projectIds);

        // Collect developer roster per accessible project scope cleanly without N+1 queries
        Map<Long, User> developerUsers = new LinkedHashMap<>();
        Map<Long, Set<String>> rolesByUser = new LinkedHashMap<>();

        for (ProjectMember pm : projectMembers) {
            User u = pm.getUser();
            if (u == null || !u.isActive()) {
                continue;
            }
            boolean isDeveloper = pm.getProjectRole() == ProjectRole.DEVELOPER
                || pm.getProjectRole() == ProjectRole.TECH_LEAD
                || u.getRoles().stream().anyMatch(r -> r.getName() == RoleName.DEVELOPER);
            if (isDeveloper || (memberId != null && memberId.equals(u.getId()))) {
                developerUsers.put(u.getId(), u);
                rolesByUser.computeIfAbsent(u.getId(), k -> new LinkedHashSet<>()).add(pm.getProjectRole().name());
            }
        }

        // Also include any active user with tasks assigned inside the scoped projects
        for (Task task : allTasks) {
            User assignee = task.getAssignee();
            if (assignee != null && assignee.isActive()) {
                developerUsers.putIfAbsent(assignee.getId(), assignee);
                rolesByUser.computeIfAbsent(assignee.getId(), k -> new LinkedHashSet<>());
                assignee.getRoles().forEach(r -> rolesByUser.get(assignee.getId()).add(r.getName().name()));
            }
        }

        if (memberId != null) {
            User filtered = developerUsers.get(memberId);
            developerUsers.clear();
            if (filtered != null) {
                developerUsers.put(memberId, filtered);
            }
        }

        LocalDate today = LocalDate.now();
        Map<TaskStatus, Long> statusCounts = new EnumMap<>(TaskStatus.class);
        for (TaskStatus st : TaskStatus.values()) {
            statusCounts.put(st, 0L);
        }

        Map<Long, List<Task>> tasksByDeveloper = new LinkedHashMap<>();
        for (Long uid : developerUsers.keySet()) {
            tasksByDeveloper.put(uid, new ArrayList<>());
        }
        List<TeamWorkloadSummaryResponse.WorkloadTaskItem> unassignedItems = new ArrayList<>();

        for (Task task : allTasks) {
            if (taskStatus != null && task.getStatus() != taskStatus) {
                continue;
            }
            if (task.getAssignee() == null) {
                if (memberId == null) {
                    unassignedItems.add(toTaskItem(task, today));
                    statusCounts.merge(task.getStatus(), 1L, Long::sum);
                }
                continue;
            }
            Long assigneeId = task.getAssignee().getId();
            if (!tasksByDeveloper.containsKey(assigneeId)) {
                continue;
            }
            tasksByDeveloper.get(assigneeId).add(task);
            statusCounts.merge(task.getStatus(), 1L, Long::sum);
        }

        long totalAssignedTasks = tasksByDeveloper.values().stream().mapToLong(List::size).sum();
        long completedAssignedTasks = 0;
        long overloadedCount = 0;
        long underutilizedCount = 0;
        long balancedCount = 0;

        List<TeamWorkloadSummaryResponse.DeveloperWorkloadItem> devItems = new ArrayList<>();
        for (Map.Entry<Long, User> entry : developerUsers.entrySet()) {
            Long uid = entry.getKey();
            User dev = entry.getValue();
            List<Task> devTasks = tasksByDeveloper.getOrDefault(uid, List.of());

            long pending = 0;
            long inProgress = 0;
            long completed = 0;
            long overdue = 0;
            long estHours = 0;
            long loggedHours = 0;
            List<TeamWorkloadSummaryResponse.WorkloadTaskItem> taskItems = new ArrayList<>();

            for (Task t : devTasks) {
                if (t.getStatus() == TaskStatus.TODO || t.getStatus() == TaskStatus.BLOCKED) {
                    pending++;
                } else if (t.getStatus() == TaskStatus.IN_PROGRESS || t.getStatus() == TaskStatus.IN_REVIEW) {
                    inProgress++;
                } else if (t.getStatus() == TaskStatus.DONE) {
                    completed++;
                }
                if (t.getDueDate() != null && t.getDueDate().isBefore(today) && t.getStatus() != TaskStatus.DONE) {
                    overdue++;
                }
                estHours += t.getEstimatedHours() != null ? t.getEstimatedHours() : 0;
                loggedHours += t.getLoggedHours() != null ? t.getLoggedHours() : 0;
                taskItems.add(toTaskItem(t, today));
            }

            long activeTasks = pending + inProgress;
            completedAssignedTasks += completed;

            WorkloadLevel level;
            if (activeTasks >= overloadThreshold) {
                level = WorkloadLevel.OVERLOADED;
                overloadedCount++;
            } else if (activeTasks <= underutilizedThreshold) {
                level = WorkloadLevel.UNDERUTILIZED;
                underutilizedCount++;
            } else {
                level = WorkloadLevel.BALANCED;
                balancedCount++;
            }

            double completionPct = devTasks.isEmpty()
                ? 0.0
                : Math.round((completed * 10000.0) / devTasks.size()) / 100.0;
            double sharePct = totalAssignedTasks == 0
                ? 0.0
                : Math.round((devTasks.size() * 10000.0) / totalAssignedTasks) / 100.0;

            devItems.add(new TeamWorkloadSummaryResponse.DeveloperWorkloadItem(
                dev.getId(),
                dev.getUsername(),
                dev.getFullName(),
                dev.getJobTitle(),
                List.copyOf(rolesByUser.getOrDefault(uid, Set.of())),
                devTasks.size(),
                pending,
                inProgress,
                completed,
                overdue,
                activeTasks,
                estHours,
                loggedHours,
                completionPct,
                sharePct,
                level,
                taskItems
            ));
        }

        devItems.sort(Comparator
            .comparingLong(TeamWorkloadSummaryResponse.DeveloperWorkloadItem::activeTasks).reversed()
            .thenComparing(TeamWorkloadSummaryResponse.DeveloperWorkloadItem::fullName, String.CASE_INSENSITIVE_ORDER));

        double overallCompletion = totalAssignedTasks == 0
            ? 0.0
            : Math.round((completedAssignedTasks * 10000.0) / totalAssignedTasks) / 100.0;

        List<TeamWorkloadSummaryResponse.StatusBreakdownItem> breakdown = Arrays.stream(TaskStatus.values())
            .map(st -> new TeamWorkloadSummaryResponse.StatusBreakdownItem(st, statusCounts.getOrDefault(st, 0L)))
            .toList();

        return new TeamWorkloadSummaryResponse(
            overloadThreshold,
            underutilizedThreshold,
            devItems.size(),
            overloadedCount,
            underutilizedCount,
            balancedCount,
            totalAssignedTasks,
            unassignedItems.size(),
            completedAssignedTasks,
            overallCompletion,
            breakdown,
            devItems,
            unassignedItems
        );
    }

    private List<Project> resolveScopedProjects(Long projectId) {
        if (projectId != null) {
            Project project = projectService.findProjectOrThrow(projectId);
            projectService.verifyProjectMemberAccess(project);
            return List.of(project);
        }
        List<Long> accessibleIds = projectService.getAccessibleProjectIdsForCurrentUser();
        if (accessibleIds == null) {
            return projectRepository.findAll();
        }
        if (accessibleIds.isEmpty()) {
            return List.of();
        }
        return projectRepository.findAllById(accessibleIds);
    }

    private int resolveThreshold(Integer override, int fallback, String name) {
        if (override == null) {
            return fallback;
        }
        if (override < 0 || override > 100) {
            throw new BadRequestException(name + " must be between 0 and 100");
        }
        return override;
    }

    private TeamWorkloadSummaryResponse.WorkloadTaskItem toTaskItem(Task t, LocalDate today) {
        boolean overdue = t.getDueDate() != null
            && t.getDueDate().isBefore(today)
            && t.getStatus() != TaskStatus.DONE;
        return new TeamWorkloadSummaryResponse.WorkloadTaskItem(
            t.getId(),
            t.getProject().getId(),
            t.getProject().getProjectKey(),
            t.getTitle(),
            t.getStatus(),
            t.getPriority(),
            t.getDueDate(),
            overdue,
            t.getEstimatedHours(),
            t.getAssignee() != null ? t.getAssignee().getId() : null,
            t.getAssignee() != null ? t.getAssignee().getUsername() : null,
            t.getSprint() != null ? t.getSprint().getId() : null,
            t.getSprint() != null ? t.getSprint().getName() : null
        );
    }

    private TeamWorkloadSummaryResponse emptySummary(int overloadThreshold, int underutilizedThreshold) {
        List<TeamWorkloadSummaryResponse.StatusBreakdownItem> breakdown = Arrays.stream(TaskStatus.values())
            .map(st -> new TeamWorkloadSummaryResponse.StatusBreakdownItem(st, 0L))
            .toList();
        return new TeamWorkloadSummaryResponse(
            overloadThreshold,
            underutilizedThreshold,
            0, 0, 0, 0, 0, 0, 0, 0.0,
            breakdown,
            List.of(),
            List.of()
        );
    }
}
