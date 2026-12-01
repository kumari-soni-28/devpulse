package com.devpulse.controller;

import com.devpulse.dto.request.GitHubImportRepositoryRequest;
import com.devpulse.dto.request.GitHubOAuthCallbackRequest;
import com.devpulse.dto.response.GitHubAuthorizeResponse;
import com.devpulse.dto.response.GitHubConnectionStatusResponse;
import com.devpulse.dto.response.GitHubRemoteRepoPageResponse;
import com.devpulse.dto.response.RepositoryResponse;
import com.devpulse.service.GitHubOAuthService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/github")
@Validated
public class GitHubController {

    private final GitHubOAuthService gitHubOAuthService;

    public GitHubController(GitHubOAuthService gitHubOAuthService) {
        this.gitHubOAuthService = gitHubOAuthService;
    }

    @GetMapping("/oauth/authorize")
    public ResponseEntity<GitHubAuthorizeResponse> getAuthorizeUrl() {
        return ResponseEntity.ok(gitHubOAuthService.createAuthorizationUrl());
    }

    @PostMapping("/oauth/callback")
    public ResponseEntity<GitHubConnectionStatusResponse> handleOAuthCallback(
            @Valid @RequestBody GitHubOAuthCallbackRequest request
    ) {
        return ResponseEntity.ok(gitHubOAuthService.completeOAuthCallback(request));
    }

    @GetMapping("/oauth/status")
    public ResponseEntity<GitHubConnectionStatusResponse> getConnectionStatus() {
        return ResponseEntity.ok(gitHubOAuthService.getConnectionStatus());
    }

    @DeleteMapping("/oauth/disconnect")
    public ResponseEntity<Void> disconnect() {
        gitHubOAuthService.disconnect();
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/repositories/remote")
    public ResponseEntity<GitHubRemoteRepoPageResponse> listRemoteRepositories(
            @RequestParam(required = false) @Size(max = 100) String query,
            @RequestParam(defaultValue = "1") @Min(1) @Max(100) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(50) int perPage
    ) {
        return ResponseEntity.ok(gitHubOAuthService.listRemoteRepositories(query, page, perPage));
    }

    @PostMapping("/repositories/import")
    @PreAuthorize("hasAnyRole('ADMIN', 'PROJECT_MANAGER')")
    public ResponseEntity<RepositoryResponse> importRepository(
            @Valid @RequestBody GitHubImportRepositoryRequest request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED).body(gitHubOAuthService.importRepository(request));
    }
}
