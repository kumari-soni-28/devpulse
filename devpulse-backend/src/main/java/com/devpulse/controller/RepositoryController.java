package com.devpulse.controller;

import com.devpulse.dto.request.RepositoryRequest;
import com.devpulse.dto.request.RepositoryUpdateRequest;
import com.devpulse.dto.response.*;
import com.devpulse.entity.enums.SyncStatus;
import com.devpulse.service.RepositoryService;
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
@RequestMapping("/api/v1/repositories")
public class RepositoryController {

    private final RepositoryService repositoryService;

    public RepositoryController(RepositoryService repositoryService) {
        this.repositoryService = repositoryService;
    }

    @PostMapping
    @PreAuthorize("hasAnyRole('ADMIN', 'PROJECT_MANAGER')")
    public ResponseEntity<RepositoryResponse> addRepository(@Valid @RequestBody RepositoryRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(repositoryService.addRepository(request));
    }

    @GetMapping
    public ResponseEntity<PagedResponse<RepositoryResponse>> getRepositories(
            @RequestParam(required = false) Long projectId,
            @RequestParam(required = false) String language,
            @RequestParam(required = false) SyncStatus syncStatus,
            @RequestParam(required = false) String search,
            @PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable
    ) {
        return ResponseEntity.ok(repositoryService.getRepositories(projectId, language, syncStatus, search, pageable));
    }

    @GetMapping("/{id}")
    public ResponseEntity<RepositoryResponse> getRepositoryById(@PathVariable Long id) {
        return ResponseEntity.ok(repositoryService.getRepositoryById(id));
    }

    @GetMapping("/{id}/details")
    public ResponseEntity<RepositoryDetailsResponse> getRepositoryDetails(@PathVariable Long id) {
        return ResponseEntity.ok(repositoryService.getRepositoryDetails(id));
    }

    @GetMapping("/{id}/contributors")
    public ResponseEntity<List<ContributorStatsResponse>> getRepositoryContributors(@PathVariable Long id) {
        return ResponseEntity.ok(repositoryService.getRepositoryContributors(id));
    }

    @GetMapping("/{id}/issues")
    public ResponseEntity<PagedResponse<IssueResponse>> getRepositoryIssues(
            @PathVariable Long id,
            @PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable
    ) {
        return ResponseEntity.ok(repositoryService.getRepositoryIssues(id, pageable));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAnyRole('ADMIN', 'PROJECT_MANAGER')")
    public ResponseEntity<RepositoryResponse> updateRepository(
            @PathVariable Long id,
            @Valid @RequestBody RepositoryUpdateRequest request
    ) {
        return ResponseEntity.ok(repositoryService.updateRepository(id, request));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAnyRole('ADMIN', 'PROJECT_MANAGER')")
    public ResponseEntity<Void> removeRepository(@PathVariable Long id) {
        repositoryService.removeRepository(id);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{id}/sync")
    public ResponseEntity<RepositoryResponse> syncRepository(@PathVariable Long id) {
        return ResponseEntity.ok(repositoryService.syncRepository(id));
    }

    @GetMapping("/{id}/commits")
    public ResponseEntity<PagedResponse<CommitResponse>> getRepositoryCommits(
            @PathVariable Long id,
            @PageableDefault(size = 20, sort = "committedAt", direction = Sort.Direction.DESC) Pageable pageable
    ) {
        return ResponseEntity.ok(repositoryService.getRepositoryCommits(id, pageable));
    }

    @GetMapping("/{id}/pull-requests")
    public ResponseEntity<PagedResponse<PullRequestResponse>> getRepositoryPullRequests(
            @PathVariable Long id,
            @PageableDefault(size = 20, sort = "prNumber", direction = Sort.Direction.DESC) Pageable pageable
    ) {
        return ResponseEntity.ok(repositoryService.getRepositoryPullRequests(id, pageable));
    }
}
