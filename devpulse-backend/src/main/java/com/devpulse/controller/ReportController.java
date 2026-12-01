package com.devpulse.controller;

import com.devpulse.dto.request.ReportGenerateRequest;
import com.devpulse.dto.response.PagedResponse;
import com.devpulse.dto.response.ReportResponse;
import com.devpulse.service.ReportService;
import jakarta.validation.Valid;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.nio.charset.StandardCharsets;

@RestController
@RequestMapping("/api/v1/reports")
public class ReportController {

    private final ReportService reportService;

    public ReportController(ReportService reportService) {
        this.reportService = reportService;
    }

    @PostMapping("/generate")
    @PreAuthorize("hasAnyRole('ADMIN', 'PROJECT_MANAGER')")
    public ResponseEntity<ReportResponse> generateReport(@Valid @RequestBody ReportGenerateRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(reportService.generateReport(request));
    }

    @GetMapping
    public ResponseEntity<PagedResponse<ReportResponse>> getReportsByProject(
            @RequestParam Long projectId,
            @PageableDefault(size = 20, sort = "generatedAt", direction = Sort.Direction.DESC) Pageable pageable
    ) {
        return ResponseEntity.ok(reportService.getReportsByProject(projectId, pageable));
    }

    @GetMapping("/{id}")
    public ResponseEntity<ReportResponse> getReportById(@PathVariable Long id) {
        return ResponseEntity.ok(reportService.getReportById(id));
    }

    @GetMapping("/{id}/export")
    public ResponseEntity<byte[]> exportReport(
            @PathVariable Long id,
            @RequestParam(defaultValue = "csv") String format
    ) {
        if ("json".equalsIgnoreCase(format)) {
            ReportResponse report = reportService.getReportById(id);
            return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"devpulse-report-" + id + ".json\"")
                .contentType(MediaType.APPLICATION_JSON)
                .body(report.summaryJson() != null ? report.summaryJson().getBytes(StandardCharsets.UTF_8) : "{}".getBytes(StandardCharsets.UTF_8));
        }
        String csv = reportService.exportReportAsCsv(id);
        return ResponseEntity.ok()
            .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"devpulse-report-" + id + ".csv\"")
            .contentType(MediaType.parseMediaType("text/csv; charset=UTF-8"))
            .body(csv.getBytes(StandardCharsets.UTF_8));
    }
}
