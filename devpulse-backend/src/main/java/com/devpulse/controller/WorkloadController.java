package com.devpulse.controller;

import com.devpulse.dto.response.TeamWorkloadSummaryResponse;
import com.devpulse.entity.enums.TaskStatus;
import com.devpulse.service.WorkloadService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/workload")
public class WorkloadController {

    private final WorkloadService workloadService;

    public WorkloadController(WorkloadService workloadService) {
        this.workloadService = workloadService;
    }

    @GetMapping("/summary")
    public ResponseEntity<TeamWorkloadSummaryResponse> getWorkloadSummary(
            @RequestParam(required = false) Long projectId,
            @RequestParam(required = false) Long memberId,
            @RequestParam(required = false) TaskStatus status,
            @RequestParam(required = false) Integer overloadThreshold,
            @RequestParam(required = false) Integer underutilizedThreshold
    ) {
        return ResponseEntity.ok(workloadService.getWorkloadSummary(
            projectId, memberId, status, overloadThreshold, underutilizedThreshold
        ));
    }
}
