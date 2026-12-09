package com.devpulse.mapper;

import com.devpulse.dto.response.TaskResponse;
import com.devpulse.entity.Task;
import com.devpulse.entity.enums.TaskStatus;
import org.springframework.stereotype.Component;

import java.time.LocalDate;

@Component
public class TaskMapper {

    public TaskResponse toResponse(Task task) {
        boolean overdue = task.getDueDate() != null
            && task.getDueDate().isBefore(LocalDate.now())
            && task.getStatus() != TaskStatus.DONE;

        return new TaskResponse(
            task.getId(),
            task.getProject().getId(),
            task.getProject().getProjectKey(),
            task.getIssue() != null ? task.getIssue().getId() : null,
            task.getIssue() != null ? task.getIssue().getIssueKey() : null,
            task.getCreatedBy().getId(),
            task.getCreatedBy().getUsername(),
            task.getAssignee() != null ? task.getAssignee().getId() : null,
            task.getAssignee() != null ? task.getAssignee().getUsername() : null,
            task.getTitle(),
            task.getDescription(),
            task.getStatus(),
            task.getPriority(),
            task.getEstimatedHours(),
            task.getLoggedHours(),
            task.getDueDate(),
            overdue,
            task.getCompletedAt(),
            task.getCreatedAt(),
            task.getUpdatedAt(),
            task.getSprint() != null ? task.getSprint().getId() : null,
            task.getSprint() != null ? task.getSprint().getName() : null
        );
    }
}
