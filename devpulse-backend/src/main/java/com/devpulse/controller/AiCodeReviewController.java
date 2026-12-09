package com.devpulse.controller;

import com.devpulse.dto.request.AiFindingStatusUpdateRequest;
import com.devpulse.dto.request.AiReviewTriggerRequest;
import com.devpulse.dto.response.*;
import com.devpulse.entity.enums.CodeIssueSeverity;
import com.devpulse.service.AiCodeReviewService;
import jakarta.validation.Valid;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/ai-reviews")
public class AiCodeReviewController {

    private final AiCodeReviewService aiCodeReviewService;

    public AiCodeReviewController(AiCodeReviewService aiCodeReviewService) {
        this.aiCodeReviewService = aiCodeReviewService;
    }

    @GetMapping("/config")
    public ResponseEntity<AiReviewConfigResponse> getConfigStatus() {
        return ResponseEntity.ok(aiCodeReviewService.getConfigStatus());
    }

    @GetMapping("/pull-requests")
    public ResponseEntity<PagedResponse<AiReviewPullRequestOptionResponse>> listSelectablePullRequests(
            @RequestParam(required = false) Long projectId,
            @PageableDefault(size = 25, sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable
    ) {
        return ResponseEntity.ok(aiCodeReviewService.listSelectablePullRequests(projectId, pageable));
    }

    @PostMapping("/pull-requests/{pullRequestId}")
    public ResponseEntity<AiReviewResponse> triggerReview(
            @PathVariable Long pullRequestId,
            @Valid @RequestBody(required = false) AiReviewTriggerRequest request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
            .body(aiCodeReviewService.triggerPullRequestReview(pullRequestId, request));
    }

    @GetMapping
    public ResponseEntity<PagedResponse<AiReviewResponse>> getReviewHistory(
            @RequestParam(required = false) Long projectId,
            @RequestParam(required = false) Long pullRequestId,
            @PageableDefault(size = 15, sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable
    ) {
        return ResponseEntity.ok(aiCodeReviewService.getReviewHistory(projectId, pullRequestId, pageable));
    }

    @GetMapping("/{id}")
    public ResponseEntity<AiReviewResponse> getReviewById(
            @PathVariable Long id,
            @RequestParam(required = false) CodeIssueSeverity severity
    ) {
        return ResponseEntity.ok(aiCodeReviewService.getReviewById(id, severity));
    }

    @PatchMapping("/findings/{findingId}/status")
    public ResponseEntity<AiReviewFindingResponse> updateFindingStatus(
            @PathVariable Long findingId,
            @Valid @RequestBody AiFindingStatusUpdateRequest request
    ) {
        return ResponseEntity.ok(aiCodeReviewService.updateFindingStatus(findingId, request));
    }
}
