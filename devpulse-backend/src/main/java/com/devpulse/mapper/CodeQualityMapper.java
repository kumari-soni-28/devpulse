package com.devpulse.mapper;

import com.devpulse.dto.response.AnalysisIntegrationResponse;
import com.devpulse.dto.response.CodeIssueResponse;
import com.devpulse.dto.response.TechnicalDebtRecordResponse;
import com.devpulse.entity.AnalysisIntegration;
import com.devpulse.entity.CodeIssue;
import com.devpulse.entity.TechnicalDebtRecord;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

@Component
public class CodeQualityMapper {

    public AnalysisIntegrationResponse toIntegrationResponse(
            AnalysisIntegration integration,
            String envServerUrl,
            boolean envTokenConfigured
    ) {
        boolean hasStoredToken = StringUtils.hasText(integration.getEncryptedToken());
        String tokenSource = hasStoredToken
            ? "ENCRYPTED_PROJECT_TOKEN"
            : (envTokenConfigured ? "ENVIRONMENT" : "NONE");
        String effectiveUrl = StringUtils.hasText(integration.getServerUrl())
            ? integration.getServerUrl()
            : (StringUtils.hasText(envServerUrl) ? envServerUrl : null);

        return new AnalysisIntegrationResponse(
            integration.getId(),
            integration.getProject().getId(),
            integration.getProject().getName(),
            integration.getProvider(),
            effectiveUrl,
            integration.getProjectKey(),
            integration.getOrganization(),
            integration.getBranchName(),
            hasStoredToken || envTokenConfigured,
            tokenSource,
            envTokenConfigured && StringUtils.hasText(envServerUrl),
            integration.isAutoSyncEnabled(),
            integration.isEnabled(),
            integration.getLastSyncStatus(),
            integration.getLastSyncError(),
            integration.getLastSyncedAt(),
            integration.getLastSuccessfulAnalysisAt()
        );
    }

    public CodeIssueResponse toCodeIssueResponse(CodeIssue issue) {
        return new CodeIssueResponse(
            issue.getId(),
            issue.getProject().getId(),
            issue.getProject().getName(),
            issue.getRepository() != null ? issue.getRepository().getId() : null,
            issue.getRepository() != null ? issue.getRepository().getFullName() : null,
            issue.getAssignee() != null ? issue.getAssignee().getId() : null,
            issue.getAssignee() != null ? issue.getAssignee().getFullName() : null,
            issue.getResolvedBy() != null ? issue.getResolvedBy().getId() : null,
            issue.getResolvedBy() != null ? issue.getResolvedBy().getFullName() : null,
            issue.getExternalIssueKey(),
            issue.getRuleId(),
            issue.getTitle(),
            issue.getDescription(),
            issue.getFilePath(),
            issue.getLineNumber(),
            issue.getProgrammingLanguage(),
            issue.getCategory(),
            issue.getSeverity(),
            issue.getDetectionSource(),
            issue.getStatus(),
            issue.getRemediationMinutes(),
            issue.isEffortEstimated(),
            issue.getResolutionNotes(),
            issue.getFirstDetectedAt(),
            issue.getLastDetectedAt(),
            issue.getResolvedAt(),
            issue.getCreatedAt(),
            issue.getUpdatedAt()
        );
    }

    public TechnicalDebtRecordResponse toDebtResponse(TechnicalDebtRecord record) {
        return new TechnicalDebtRecordResponse(
            record.getId(),
            record.getProject().getId(),
            record.getProject().getName(),
            record.getRepository() != null ? record.getRepository().getId() : null,
            record.getRepository() != null ? record.getRepository().getFullName() : null,
            record.getCodeIssue() != null ? record.getCodeIssue().getId() : null,
            record.getAssignee() != null ? record.getAssignee().getId() : null,
            record.getAssignee() != null ? record.getAssignee().getFullName() : null,
            record.getCreatedBy() != null ? record.getCreatedBy().getId() : null,
            record.getCreatedBy() != null ? record.getCreatedBy().getFullName() : null,
            record.getTitle(),
            record.getDescription(),
            record.getProgrammingLanguage(),
            record.getSeverity(),
            record.getCategory(),
            record.getSourceTool(),
            record.getEstimatedMinutes(),
            record.isEstimated(),
            record.getRemainingMinutes(),
            record.getRemediationStatus(),
            record.getNotes(),
            record.getResolvedAt(),
            record.getCreatedAt(),
            record.getUpdatedAt()
        );
    }
}
