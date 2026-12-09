package com.devpulse.controller;

import com.devpulse.dto.request.SecurityAlertStatusUpdateRequest;
import com.devpulse.dto.response.*;
import com.devpulse.entity.enums.SecurityAlertStatus;
import com.devpulse.entity.enums.SecurityEventType;
import com.devpulse.entity.enums.SecuritySeverity;
import com.devpulse.service.SecurityMonitoringService;
import jakarta.validation.Valid;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;

@RestController
@RequestMapping("/api/v1/security")
@PreAuthorize("hasRole('ADMIN')")
public class SecurityMonitoringController {

    private final SecurityMonitoringService securityMonitoringService;

    public SecurityMonitoringController(SecurityMonitoringService securityMonitoringService) {
        this.securityMonitoringService = securityMonitoringService;
    }

    @GetMapping("/overview")
    public ResponseEntity<SecurityOverviewResponse> getOverview(@RequestParam(defaultValue = "14") int days) {
        return ResponseEntity.ok(securityMonitoringService.getOverview(days));
    }

    @GetMapping("/events")
    public ResponseEntity<PagedResponse<SecurityEventResponse>> getEvents(
            @RequestParam(required = false) SecurityEventType eventType,
            @RequestParam(required = false) SecuritySeverity severity,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate,
            @RequestParam(required = false) String search,
            @PageableDefault(size = 20, sort = "occurredAt", direction = Sort.Direction.DESC) Pageable pageable
    ) {
        return ResponseEntity.ok(securityMonitoringService.searchEvents(eventType, severity, startDate, endDate, search, pageable));
    }

    @GetMapping("/events/{id}")
    public ResponseEntity<SecurityEventResponse> getEventById(@PathVariable Long id) {
        return ResponseEntity.ok(securityMonitoringService.getEventById(id));
    }

    @GetMapping("/alerts")
    public ResponseEntity<PagedResponse<SecurityAlertResponse>> getAlerts(
            @RequestParam(required = false) SecurityAlertStatus status,
            @PageableDefault(size = 20, sort = "detectedAt", direction = Sort.Direction.DESC) Pageable pageable
    ) {
        return ResponseEntity.ok(securityMonitoringService.getAlerts(status, pageable));
    }

    @PatchMapping("/alerts/{id}/status")
    public ResponseEntity<SecurityAlertResponse> updateAlertStatus(
            @PathVariable Long id,
            @Valid @RequestBody SecurityAlertStatusUpdateRequest request
    ) {
        return ResponseEntity.ok(securityMonitoringService.updateAlertStatus(id, request.status()));
    }
}
