package com.devpulse.dto.response;

import java.util.List;

public record SprintBoardResponse(
    SprintResponse sprint,
    List<TaskResponse> tasks,
    List<TaskResponse> backlogTasks,
    List<IssueResponse> availableIssues,
    SprintBurndownResponse burndown
) {
}
