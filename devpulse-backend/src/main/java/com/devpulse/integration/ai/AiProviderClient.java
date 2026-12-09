package com.devpulse.integration.ai;

import com.devpulse.entity.enums.AiFindingCategory;
import com.devpulse.entity.enums.CodeIssueSeverity;

import java.util.List;

public interface AiProviderClient {

    boolean isConfigured();

    String getProviderName();

    String getModelName();

    AiReviewAnalysisResult analyzePullRequestDiff(AiReviewPromptContext context);

    record AiReviewPromptContext(
            String repositoryFullName,
            int prNumber,
            String prTitle,
            String sourceBranch,
            String targetBranch,
            String sanitizedDescription,
            String sanitizedDiff,
            List<String> focusAreas
    ) {}

    record AiFindingDraft(
            CodeIssueSeverity severity,
            AiFindingCategory category,
            String title,
            String description,
            String filePath,
            String lineReference,
            String suggestion
    ) {}

    record AiReviewAnalysisResult(
            String summary,
            List<AiFindingDraft> findings
    ) {}
}
