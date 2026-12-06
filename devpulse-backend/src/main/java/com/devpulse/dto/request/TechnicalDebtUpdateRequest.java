package com.devpulse.dto.request;

import com.devpulse.entity.enums.TechnicalDebtStatus;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record TechnicalDebtUpdateRequest(
    @NotNull(message = "Remediation status is required")
    TechnicalDebtStatus remediationStatus,

    @Min(value = 0, message = "Remaining minutes must be >= 0")
    Integer remainingMinutes,

    @Size(max = 2000, message = "Notes cannot exceed 2000 characters")
    String notes
) {
}
