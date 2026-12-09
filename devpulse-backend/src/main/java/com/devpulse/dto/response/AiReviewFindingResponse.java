package com.devpulse.dto.response;

import com.devpulse.entity.enums.AiFindingCategory;
import com.devpulse.entity.enums.AiFindingStatus;
import com.devpulse.entity.enums.CodeIssueSeverity;

import java.time.Instant;

public record AiReviewFindingResponse(
    Long id,
    Long reviewId,
    CodeIssueSeverity severity,
    AiFindingCategory category,
    AiFindingStatus status,
    String title,
    String description,
    String filePath,
    String lineReference,
    String suggestion,
    Long reviewedById,
    String reviewedByUsername,
    Instant reviewedAt
) {
}
