package com.devpulse.dto.response;

import com.devpulse.entity.enums.SprintStatus;

import java.time.LocalDate;
import java.util.List;

public record SprintBurndownResponse(
    Long sprintId,
    String sprintName,
    SprintStatus status,
    LocalDate startDate,
    LocalDate endDate,
    long totalTasks,
    long completedTasks,
    long remainingTasks,
    long totalEstimatedHours,
    long remainingEstimatedHours,
    double completionPercentage,
    List<BurndownPoint> points
) {
    public record BurndownPoint(
        LocalDate date,
        double idealRemainingTasks,
        Integer actualRemainingTasks,
        double idealRemainingHours,
        Integer actualRemainingHours,
        long completedOnDay
    ) {}
}
