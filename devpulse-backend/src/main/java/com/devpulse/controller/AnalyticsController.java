package com.devpulse.controller;

import com.devpulse.dto.response.DeveloperAnalyticsResponse;
import com.devpulse.service.AnalyticsService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/analytics")
public class AnalyticsController {

    private final AnalyticsService analyticsService;

    public AnalyticsController(AnalyticsService analyticsService) {
        this.analyticsService = analyticsService;
    }

    @GetMapping("/developers")
    public ResponseEntity<DeveloperAnalyticsResponse> getDeveloperAnalytics(
            @RequestParam(required = false) Long projectId,
            @RequestParam(defaultValue = "30") int days
    ) {
        return ResponseEntity.ok(analyticsService.getDeveloperAnalytics(projectId, days));
    }
}
