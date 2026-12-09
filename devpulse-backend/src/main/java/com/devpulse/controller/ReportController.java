package com.devpulse.controller;

import com.devpulse.dto.request.ReportGenerateRequest;
import com.devpulse.dto.response.PagedResponse;
import com.devpulse.dto.response.ReportPreviewResponse;
import com.devpulse.dto.response.ReportResponse;
import com.devpulse.entity.enums.ReportType;
import com.devpulse.service.ReportService;
import com.devpulse.service.report.ReportDatasetService;
import jakarta.validation.Valid;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;

@RestController
@RequestMapping("/api/v1/reports")
public class ReportController {

    private final ReportService reportService;
    private final ReportDatasetService reportDatasetService;

    public ReportController(ReportService reportService, ReportDatasetService reportDatasetService) {
        this.reportService = reportService;
        this.reportDatasetService = reportDatasetService;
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

    @GetMapping("/preview")
    public ResponseEntity<ReportPreviewResponse> previewCustomReport(
            @RequestParam Long projectId,
            @RequestParam(defaultValue = "WEEKLY_PROJECT") ReportType reportType,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate periodStart,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate periodEnd,
            @RequestParam(required = false) Long developerId
    ) {
        return ResponseEntity.ok(reportDatasetService.buildPreview(projectId, reportType, periodStart, periodEnd, developerId, null));
    }

    @GetMapping("/export-custom")
    public ResponseEntity<byte[]> exportCustomReport(
            @RequestParam Long projectId,
            @RequestParam(defaultValue = "WEEKLY_PROJECT") ReportType reportType,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate periodStart,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate periodEnd,
            @RequestParam(required = false) Long developerId,
            @RequestParam(defaultValue = "pdf") String format
    ) {
        ReportPreviewResponse preview = reportDatasetService.buildPreview(projectId, reportType, periodStart, periodEnd, developerId, null);
        String slug = preview.projectKey().toLowerCase() + "-" + reportType.name().toLowerCase();
        if ("pdf".equalsIgnoreCase(format)) {
            byte[] pdfBytes = reportDatasetService.exportPdf(preview);
            return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"devpulse-" + slug + ".pdf\"")
                .contentType(MediaType.APPLICATION_PDF)
                .body(pdfBytes);
        }
        byte[] csvBytes = reportDatasetService.exportCsv(preview);
        return ResponseEntity.ok()
            .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"devpulse-" + slug + ".csv\"")
            .contentType(MediaType.parseMediaType("text/csv; charset=UTF-8"))
            .body(csvBytes);
    }

    @GetMapping("/{id}/export")
    public ResponseEntity<byte[]> exportReport(
            @PathVariable Long id,
            @RequestParam(defaultValue = "csv") String format
    ) {
        if ("pdf".equalsIgnoreCase(format)) {
            byte[] pdfBytes = reportService.exportReportAsPdf(id);
            return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"devpulse-report-" + id + ".pdf\"")
                .contentType(MediaType.APPLICATION_PDF)
                .body(pdfBytes);
        }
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
