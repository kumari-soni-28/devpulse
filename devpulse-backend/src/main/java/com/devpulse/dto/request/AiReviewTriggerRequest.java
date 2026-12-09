package com.devpulse.dto.request;

import jakarta.validation.constraints.Size;

import java.util.List;

public record AiReviewTriggerRequest(
    @Size(max = 6, message = "At most 6 focus areas may be requested")
    List<@Size(max = 40) String> focusAreas
) {
}
