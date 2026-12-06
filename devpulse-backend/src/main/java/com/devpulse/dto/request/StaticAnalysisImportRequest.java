package com.devpulse.dto.request;

import com.devpulse.entity.enums.AnalysisProvider;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record StaticAnalysisImportRequest(
    @NotNull(message = "Project ID is required")
    Long projectId,

    Long repositoryId,

    @NotNull(message = "Static analysis tool is required")
    AnalysisProvider tool,

    @Size(max = 60, message = "Language cannot exceed 60 characters")
    String language,

    @Size(max = 120, message = "Branch name cannot exceed 120 characters")
    String branchName,

    @Min(value = 1, message = "Lines of code must be positive")
    Integer linesOfCode,

    @NotBlank(message = "Report content is required")
    String reportContent
) {
}
