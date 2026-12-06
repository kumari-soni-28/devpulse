package com.devpulse.dto.request;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;

public record QualityGateConfigRequest(
    @Min(value = 0, message = "Max critical issues must be >= 0")
    Integer maxCriticalIssues,

    @Min(value = 0, message = "Max high issues must be >= 0")
    Integer maxHighIssues,

    @DecimalMin(value = "0.0", message = "Minimum coverage must be >= 0")
    @DecimalMax(value = "100.0", message = "Minimum coverage must be <= 100")
    Double minTestCoverage,

    @DecimalMin(value = "0.0", message = "Maximum duplication must be >= 0")
    @DecimalMax(value = "100.0", message = "Maximum duplication must be <= 100")
    Double maxDuplicationPercentage,

    @Min(value = 0, message = "Max technical debt minutes must be >= 0")
    Integer maxTechnicalDebtMinutes,

    boolean enforceSonarQualityGate
) {
}
