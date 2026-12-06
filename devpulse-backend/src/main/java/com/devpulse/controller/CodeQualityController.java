package com.devpulse.controller;

import com.devpulse.dto.request.*;
import com.devpulse.dto.response.*;
import com.devpulse.entity.enums.*;
import com.devpulse.service.CodeQualityService;
import com.devpulse.service.QualityGateService;
import com.devpulse.service.TechnicalDebtService;
import jakarta.validation.Valid;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;

@RestController
@RequestMapping("/api/v1/quality")
public class CodeQualityController {

    private final CodeQualityService codeQualityService;
    private final TechnicalDebtService technicalDebtService;
    private final QualityGateService qualityGateService;

    public CodeQualityController(
            CodeQualityService codeQualityService,
            TechnicalDebtService technicalDebtService,
            QualityGateService qualityGateService
    ) {
        this.codeQualityService = codeQualityService;
        this.technicalDebtService = technicalDebtService;
        this.qualityGateService = qualityGateService;
    }

    @GetMapping("/dashboard")
    public ResponseEntity<CodeQualityDashboardResponse> getDashboard(
            @RequestParam(required = false) Long projectId,
            @RequestParam(required = false) Long repositoryId,
            @RequestParam(required = false) String language,
            @RequestParam(required = false) CodeIssueSeverity severity,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate,
            @RequestParam(defaultValue = "WEEKLY") String period
    ) {
        return ResponseEntity.ok(codeQualityService.getQualityDashboard(
            projectId, repositoryId, language, severity, startDate, endDate, period
        ));
    }

    @GetMapping("/projects/{projectId}/integration")
    public ResponseEntity<AnalysisIntegrationResponse> getIntegration(@PathVariable Long projectId) {
        return ResponseEntity.ok(codeQualityService.getIntegration(projectId));
    }

    @PutMapping("/projects/{projectId}/integration")
    @PreAuthorize("hasAnyRole('ADMIN', 'PROJECT_MANAGER')")
    public ResponseEntity<AnalysisIntegrationResponse> configureIntegration(
            @PathVariable Long projectId,
            @Valid @RequestBody SonarIntegrationConfigRequest request
    ) {
        return ResponseEntity.ok(codeQualityService.configureIntegration(projectId, request));
    }

    @PostMapping("/projects/{projectId}/sync/sonarqube")
    @PreAuthorize("hasAnyRole('ADMIN', 'PROJECT_MANAGER')")
    public ResponseEntity<AnalysisIntegrationResponse> syncSonarQube(@PathVariable Long projectId) {
        return ResponseEntity.ok(codeQualityService.syncSonarQube(projectId));
    }

    @PostMapping("/analyses/import")
    @PreAuthorize("hasAnyRole('ADMIN', 'PROJECT_MANAGER')")
    public ResponseEntity<CodeQualityDashboardResponse.SnapshotSummaryItem> importStaticAnalysis(
            @Valid @RequestBody StaticAnalysisImportRequest request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED).body(codeQualityService.importStaticAnalysis(request));
    }

    @GetMapping("/issues")
    public ResponseEntity<PagedResponse<CodeIssueResponse>> getCodeIssues(
            @RequestParam(required = false) Long projectId,
            @RequestParam(required = false) Long repositoryId,
            @RequestParam(required = false) CodeIssueSeverity severity,
            @RequestParam(required = false) CodeIssueCategory category,
            @RequestParam(required = false) CodeIssueStatus status,
            @RequestParam(required = false) String language,
            @RequestParam(required = false) AnalysisProvider detectionSource,
            @RequestParam(required = false) Long assigneeId,
            @RequestParam(required = false) String search,
            @PageableDefault(size = 20, sort = "lastDetectedAt", direction = Sort.Direction.DESC) Pageable pageable
    ) {
        return ResponseEntity.ok(codeQualityService.getCodeIssues(
            projectId, repositoryId, severity, category, status, language, detectionSource, assigneeId, search, pageable
        ));
    }

    @GetMapping("/issues/{id}")
    public ResponseEntity<CodeIssueDetailResponse> getCodeIssueDetails(@PathVariable Long id) {
        return ResponseEntity.ok(codeQualityService.getCodeIssueDetails(id));
    }

    @PatchMapping("/issues/{id}/assign")
    public ResponseEntity<CodeIssueResponse> assignCodeIssue(
            @PathVariable Long id,
            @RequestBody(required = false) CodeIssueAssignRequest request
    ) {
        return ResponseEntity.ok(codeQualityService.assignCodeIssue(id, request));
    }

    @PatchMapping("/issues/{id}/status")
    public ResponseEntity<CodeIssueResponse> updateCodeIssueStatus(
            @PathVariable Long id,
            @Valid @RequestBody CodeIssueStatusUpdateRequest request
    ) {
        return ResponseEntity.ok(codeQualityService.updateCodeIssueStatus(id, request));
    }

    @GetMapping("/debt/summary")
    public ResponseEntity<TechnicalDebtSummaryResponse> getDebtSummary(
            @RequestParam(required = false) Long projectId,
            @RequestParam(required = false) Long repositoryId,
            @RequestParam(required = false) String language,
            @RequestParam(required = false) CodeIssueSeverity severity,
            @RequestParam(defaultValue = "WEEKLY") String period
    ) {
        return ResponseEntity.ok(technicalDebtService.getDebtSummary(
            projectId, repositoryId, language, severity, period
        ));
    }

    @GetMapping("/debt/records")
    public ResponseEntity<PagedResponse<TechnicalDebtRecordResponse>> getDebtRecords(
            @RequestParam(required = false) Long projectId,
            @RequestParam(required = false) Long repositoryId,
            @RequestParam(required = false) TechnicalDebtStatus status,
            @RequestParam(required = false) CodeIssueSeverity severity,
            @RequestParam(required = false) String language,
            @RequestParam(required = false) String search,
            @PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable
    ) {
        return ResponseEntity.ok(technicalDebtService.getDebtRecords(
            projectId, repositoryId, status, severity, language, search, pageable
        ));
    }

    @PostMapping("/debt/records")
    public ResponseEntity<TechnicalDebtRecordResponse> createDebtRecord(
            @Valid @RequestBody TechnicalDebtCreateRequest request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED).body(technicalDebtService.createDebtRecord(request));
    }

    @PatchMapping("/debt/records/{id}/assign")
    public ResponseEntity<TechnicalDebtRecordResponse> assignDebtRecord(
            @PathVariable Long id,
            @RequestBody(required = false) CodeIssueAssignRequest request
    ) {
        return ResponseEntity.ok(technicalDebtService.assignDebtRecord(id, request));
    }

    @PatchMapping("/debt/records/{id}/status")
    public ResponseEntity<TechnicalDebtRecordResponse> updateDebtRecord(
            @PathVariable Long id,
            @Valid @RequestBody TechnicalDebtUpdateRequest request
    ) {
        return ResponseEntity.ok(technicalDebtService.updateDebtRecord(id, request));
    }

    @GetMapping("/projects/{projectId}/quality-gate")
    public ResponseEntity<QualityGateStatusResponse> getQualityGate(@PathVariable Long projectId) {
        return ResponseEntity.ok(qualityGateService.getQualityGateStatus(projectId));
    }

    @PutMapping("/projects/{projectId}/quality-gate")
    @PreAuthorize("hasAnyRole('ADMIN', 'PROJECT_MANAGER')")
    public ResponseEntity<QualityGateStatusResponse> updateQualityGate(
            @PathVariable Long projectId,
            @Valid @RequestBody QualityGateConfigRequest request
    ) {
        return ResponseEntity.ok(qualityGateService.updateQualityGate(projectId, request));
    }
}
