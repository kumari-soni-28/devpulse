package com.devpulse.dto.request;

import com.devpulse.entity.enums.ReportType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;

public record ReportGenerateRequest(
    @NotNull(message = "Project ID is required")
    Long projectId,

    @NotBlank(message = "Report title is required")
    @Size(max = 200)
    String title,

    @NotNull(message = "Report type is required")
    ReportType reportType,

    @NotNull(message = "Period start date is required")
    LocalDate periodStart,

    @NotNull(message = "Period end date is required")
    LocalDate periodEnd
) {
}
