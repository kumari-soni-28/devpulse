package com.devpulse.dto.response;

import com.devpulse.entity.enums.Priority;
import com.devpulse.entity.enums.TaskStatus;
import com.devpulse.entity.enums.WorkloadLevel;

import java.time.LocalDate;
import java.util.List;

public record TeamWorkloadSummaryResponse(
    int overloadThreshold,
    int underutilizedThreshold,
    long totalDevelopers,
    long overloadedCount,
    long underutilizedCount,
    long balancedCount,
    long totalAssignedTasks,
    long unassignedTasksCount,
    long completedAssignedTasks,
    double overallCompletionPercentage,
    List<StatusBreakdownItem> statusBreakdown,
    List<DeveloperWorkloadItem> developers,
    List<WorkloadTaskItem> unassignedTasks
) {
    public record StatusBreakdownItem(
        TaskStatus status,
        long count
    ) {}

    public record DeveloperWorkloadItem(
        Long userId,
        String username,
        String fullName,
        String jobTitle,
        List<String> projectRoles,
        long totalTasks,
        long pendingTasks,
        long inProgressTasks,
        long completedTasks,
        long overdueTasks,
        long activeTasks,
        long estimatedHours,
        long loggedHours,
        double completionPercentage,
        double workloadSharePercent,
        WorkloadLevel workloadLevel,
        List<WorkloadTaskItem> tasks
    ) {}

    public record WorkloadTaskItem(
        Long id,
        Long projectId,
        String projectKey,
        String title,
        TaskStatus status,
        Priority priority,
        LocalDate dueDate,
        boolean overdue,
        Integer estimatedHours,
        Long assigneeId,
        String assigneeUsername,
        Long sprintId,
        String sprintName
    ) {}
}
