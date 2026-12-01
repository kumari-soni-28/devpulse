package com.devpulse.controller;

import com.devpulse.dto.request.*;
import com.devpulse.dto.response.IssueHistoryResponse;
import com.devpulse.dto.response.IssueResponse;
import com.devpulse.dto.response.PagedResponse;
import com.devpulse.entity.enums.IssueStatus;
import com.devpulse.entity.enums.Priority;
import com.devpulse.entity.enums.Severity;
import com.devpulse.service.IssueService;
import jakarta.validation.Valid;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/issues")
public class IssueController {

    private final IssueService issueService;

    public IssueController(IssueService issueService) {
        this.issueService = issueService;
    }

    @PostMapping
    public ResponseEntity<IssueResponse> createIssue(@Valid @RequestBody IssueCreateRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(issueService.createIssue(request));
    }

    @GetMapping
    public ResponseEntity<PagedResponse<IssueResponse>> getIssues(
            @RequestParam(required = false) Long projectId,
            @RequestParam(required = false) Long repositoryId,
            @RequestParam(required = false) IssueStatus status,
            @RequestParam(required = false) Priority priority,
            @RequestParam(required = false) Severity severity,
            @RequestParam(required = false) Long assigneeId,
            @RequestParam(required = false) Boolean overdue,
            @RequestParam(required = false) String search,
            @PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable
    ) {
        return ResponseEntity.ok(
            issueService.getIssues(projectId, repositoryId, status, priority, severity, assigneeId, overdue, search, pageable)
        );
    }

    @GetMapping("/{id}")
    public ResponseEntity<IssueResponse> getIssueById(@PathVariable Long id) {
        return ResponseEntity.ok(issueService.getIssueById(id));
    }

    @GetMapping("/{id}/history")
    public ResponseEntity<List<IssueHistoryResponse>> getIssueHistory(@PathVariable Long id) {
        return ResponseEntity.ok(issueService.getIssueHistory(id));
    }

    @PutMapping("/{id}")
    public ResponseEntity<IssueResponse> updateIssue(
            @PathVariable Long id,
            @Valid @RequestBody IssueUpdateRequest request
    ) {
        return ResponseEntity.ok(issueService.updateIssue(id, request));
    }

    @PatchMapping("/{id}/assign")
    public ResponseEntity<IssueResponse> assignIssue(
            @PathVariable Long id,
            @Valid @RequestBody IssueAssignRequest request
    ) {
        return ResponseEntity.ok(issueService.assignIssue(id, request));
    }

    @PatchMapping("/{id}/status")
    public ResponseEntity<IssueResponse> updateIssueStatus(
            @PathVariable Long id,
            @Valid @RequestBody IssueStatusUpdateRequest request
    ) {
        return ResponseEntity.ok(issueService.updateIssueStatus(id, request));
    }

    @PatchMapping("/{id}/priority")
    @PreAuthorize("hasAnyRole('ADMIN', 'PROJECT_MANAGER')")
    public ResponseEntity<IssueResponse> updateIssuePriority(
            @PathVariable Long id,
            @Valid @RequestBody IssuePriorityUpdateRequest request
    ) {
        return ResponseEntity.ok(issueService.updateIssuePriority(id, request));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAnyRole('ADMIN', 'PROJECT_MANAGER')")
    public ResponseEntity<Void> deleteIssue(@PathVariable Long id) {
        issueService.deleteIssue(id);
        return ResponseEntity.noContent().build();
    }
}
