package com.devpulse.controller;

import com.devpulse.dto.request.*;
import com.devpulse.dto.response.*;
import com.devpulse.entity.enums.SprintStatus;
import com.devpulse.service.SprintService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/sprints")
public class SprintController {

    private final SprintService sprintService;

    public SprintController(SprintService sprintService) {
        this.sprintService = sprintService;
    }

    @PostMapping
    @PreAuthorize("hasAnyRole('ADMIN', 'PROJECT_MANAGER')")
    public ResponseEntity<SprintResponse> createSprint(@Valid @RequestBody SprintRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(sprintService.createSprint(request));
    }

    @GetMapping
    public ResponseEntity<List<SprintResponse>> getSprints(
            @RequestParam(required = false) Long projectId,
            @RequestParam(required = false) SprintStatus status
    ) {
        return ResponseEntity.ok(sprintService.getSprints(projectId, status));
    }

    @GetMapping("/{id}")
    public ResponseEntity<SprintResponse> getSprintById(@PathVariable Long id) {
        return ResponseEntity.ok(sprintService.getSprintById(id));
    }

    @GetMapping("/{id}/board")
    public ResponseEntity<SprintBoardResponse> getSprintBoard(@PathVariable Long id) {
        return ResponseEntity.ok(sprintService.getSprintBoard(id));
    }

    @GetMapping("/{id}/burndown")
    public ResponseEntity<SprintBurndownResponse> getSprintBurndown(@PathVariable Long id) {
        return ResponseEntity.ok(sprintService.getSprintBurndown(id));
    }

    @GetMapping("/projects/{projectId}/backlog")
    public ResponseEntity<List<TaskResponse>> getProjectBacklog(@PathVariable Long projectId) {
        return ResponseEntity.ok(sprintService.getProjectBacklog(projectId));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAnyRole('ADMIN', 'PROJECT_MANAGER')")
    public ResponseEntity<SprintResponse> updateSprint(
            @PathVariable Long id,
            @Valid @RequestBody SprintUpdateRequest request
    ) {
        return ResponseEntity.ok(sprintService.updateSprint(id, request));
    }

    @PatchMapping("/{id}/status")
    @PreAuthorize("hasAnyRole('ADMIN', 'PROJECT_MANAGER')")
    public ResponseEntity<SprintResponse> updateSprintStatus(
            @PathVariable Long id,
            @Valid @RequestBody SprintStatusUpdateRequest request
    ) {
        return ResponseEntity.ok(sprintService.updateSprintStatus(id, request));
    }

    @PostMapping("/{id}/tasks")
    @PreAuthorize("hasAnyRole('ADMIN', 'PROJECT_MANAGER')")
    public ResponseEntity<SprintResponse> assignItemsToSprint(
            @PathVariable Long id,
            @RequestBody SprintTaskAssignRequest request
    ) {
        return ResponseEntity.ok(sprintService.assignItemsToSprint(id, request));
    }

    @PatchMapping("/tasks/{taskId}/move")
    @PreAuthorize("hasAnyRole('ADMIN', 'PROJECT_MANAGER')")
    public ResponseEntity<TaskResponse> moveTask(
            @PathVariable Long taskId,
            @RequestBody(required = false) SprintTaskMoveRequest request
    ) {
        return ResponseEntity.ok(sprintService.moveTaskBetweenSprintsOrBacklog(taskId, request));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAnyRole('ADMIN', 'PROJECT_MANAGER')")
    public ResponseEntity<Void> deleteSprint(@PathVariable Long id) {
        sprintService.deleteSprint(id);
        return ResponseEntity.noContent().build();
    }
}
