package com.devpulse.controller;

import com.devpulse.dto.response.ProjectHealthResponse;
import com.devpulse.service.ProjectHealthService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/projects/{projectId}/health")
public class ProjectHealthController {

    private final ProjectHealthService projectHealthService;

    public ProjectHealthController(ProjectHealthService projectHealthService) {
        this.projectHealthService = projectHealthService;
    }

    @GetMapping
    public ResponseEntity<ProjectHealthResponse> getProjectHealth(@PathVariable Long projectId) {
        return ResponseEntity.ok(projectHealthService.evaluateProjectHealthAuthorized(projectId));
    }

    @PostMapping("/snapshot")
    @PreAuthorize("hasAnyRole('ADMIN', 'PROJECT_MANAGER')")
    public ResponseEntity<ProjectHealthResponse> captureSnapshot(@PathVariable Long projectId) {
        return ResponseEntity.status(HttpStatus.CREATED).body(projectHealthService.captureSnapshotAuthorized(projectId));
    }

    @GetMapping("/history")
    public ResponseEntity<List<ProjectHealthResponse.HealthHistoryPoint>> getHistory(@PathVariable Long projectId) {
        return ResponseEntity.ok(projectHealthService.getHealthHistoryAuthorized(projectId));
    }
}
