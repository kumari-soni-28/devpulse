package com.devpulse.service;

import com.devpulse.config.AppProperties;
import com.devpulse.dto.request.AiFindingStatusUpdateRequest;
import com.devpulse.dto.request.AiReviewTriggerRequest;
import com.devpulse.dto.response.*;
import com.devpulse.entity.*;
import com.devpulse.entity.enums.AiReviewStatus;
import com.devpulse.entity.enums.CodeIssueSeverity;
import com.devpulse.exception.AiProviderUnavailableException;
import com.devpulse.exception.BadRequestException;
import com.devpulse.exception.ResourceNotFoundException;
import com.devpulse.exception.TooManyRequestsException;
import com.devpulse.integration.GitHubIntegrationClient;
import com.devpulse.integration.ai.AiProviderClient;
import com.devpulse.integration.ai.SecretRedactor;
import com.devpulse.repository.AiCodeReviewRepository;
import com.devpulse.repository.AiReviewFindingRepository;
import com.devpulse.repository.GitHubConnectionRepository;
import com.devpulse.repository.PullRequestRepository;
import com.devpulse.security.SecurityUtils;
import com.devpulse.security.TokenEncryptionService;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.Instant;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

@Service
public class AiCodeReviewService {

    public static final String ADVISORY_NOTICE =
        "Advisory AI suggestions only. Human verification is required; DevPulse never modifies source code or merges pull requests automatically.";

    private final AiCodeReviewRepository reviewRepository;
    private final AiReviewFindingRepository findingRepository;
    private final PullRequestRepository pullRequestRepository;
    private final GitHubConnectionRepository gitHubConnectionRepository;
    private final TokenEncryptionService tokenEncryptionService;
    private final GitHubIntegrationClient gitHubClient;
    private final AiProviderClient aiProviderClient;
    private final SecretRedactor secretRedactor;
    private final ProjectService projectService;
    private final UserService userService;
    private final ActivityLogService activityLogService;
    private final AppProperties appProperties;
    private final Map<Long, Deque<Instant>> requestTimestampsByUser = new ConcurrentHashMap<>();

    public AiCodeReviewService(
            AiCodeReviewRepository reviewRepository,
            AiReviewFindingRepository findingRepository,
            PullRequestRepository pullRequestRepository,
            GitHubConnectionRepository gitHubConnectionRepository,
            TokenEncryptionService tokenEncryptionService,
            GitHubIntegrationClient gitHubClient,
            AiProviderClient aiProviderClient,
            SecretRedactor secretRedactor,
            ProjectService projectService,
            UserService userService,
            ActivityLogService activityLogService,
            AppProperties appProperties
    ) {
        this.reviewRepository = reviewRepository;
        this.findingRepository = findingRepository;
        this.pullRequestRepository = pullRequestRepository;
        this.gitHubConnectionRepository = gitHubConnectionRepository;
        this.tokenEncryptionService = tokenEncryptionService;
        this.gitHubClient = gitHubClient;
        this.aiProviderClient = aiProviderClient;
        this.secretRedactor = secretRedactor;
        this.projectService = projectService;
        this.userService = userService;
        this.activityLogService = activityLogService;
        this.appProperties = appProperties;
    }

    @Transactional(readOnly = true)
    public AiReviewConfigResponse getConfigStatus() {
        boolean enabled = appProperties.getAi().isEnabled();
        boolean configured = aiProviderClient.isConfigured();
        String message;
        if (!enabled) {
            message = "AI code review is disabled by server configuration (AI_REVIEW_ENABLED=false).";
        } else if (!configured) {
            message = "External AI credentials are not configured (AI_API_KEY is unset). No synthetic fallback responses will be generated.";
        } else {
            message = "External AI review provider ready (" + aiProviderClient.getProviderName() + " / " + aiProviderClient.getModelName() + ").";
        }
        return new AiReviewConfigResponse(
            enabled,
            configured,
            aiProviderClient.getProviderName(),
            aiProviderClient.getModelName(),
            appProperties.getAi().getMaxDiffChars(),
            message
        );
    }

    @Transactional(readOnly = true)
    public PagedResponse<AiReviewPullRequestOptionResponse> listSelectablePullRequests(Long projectId, Pageable pageable) {
        if (projectId != null) {
            Project project = projectService.findProjectOrThrow(projectId);
            projectService.verifyProjectMemberAccess(project);
        }
        List<Long> accessibleIds = projectService.getAccessibleProjectIdsForCurrentUser();
        if (accessibleIds != null && accessibleIds.isEmpty()) {
            return emptyPage(pageable);
        }
        boolean filterByProjects = accessibleIds != null;
        Collection<Long> idsParam = filterByProjects ? accessibleIds : List.of(-1L);

        Page<PullRequest> page = pullRequestRepository.findAccessiblePullRequests(filterByProjects, idsParam, projectId, pageable);
        return PagedResponse.from(page, pr -> new AiReviewPullRequestOptionResponse(
            pr.getId(),
            pr.getRepository().getProject().getId(),
            pr.getRepository().getProject().getProjectKey(),
            pr.getRepository().getId(),
            pr.getRepository().getFullName(),
            pr.getPrNumber(),
            pr.getTitle(),
            pr.getState(),
            pr.getSourceBranch(),
            pr.getTargetBranch(),
            pr.getAdditions(),
            pr.getDeletions(),
            pr.getAuthor() != null ? pr.getAuthor().getUsername() : null,
            pr.getCreatedAt()
        ));
    }

    @Transactional
    public AiReviewResponse triggerPullRequestReview(Long pullRequestId, AiReviewTriggerRequest request) {
        PullRequest pr = pullRequestRepository.findById(pullRequestId)
            .orElseThrow(() -> new ResourceNotFoundException("Pull request not found with id: " + pullRequestId));
        Repository repo = pr.getRepository();
        Project project = repo.getProject();
        projectService.verifyProjectMemberAccess(project);

        if (!aiProviderClient.isConfigured()) {
            throw new AiProviderUnavailableException(
                "AI code review is unavailable: configure AI_API_KEY on the backend before running a review."
            );
        }

        User actor = userService.findUserOrThrow(SecurityUtils.getCurrentUserId());
        enforceHourlyRateLimit(actor.getId());

        String githubToken = gitHubConnectionRepository.findByUserId(actor.getId())
            .map(c -> tokenEncryptionService.decrypt(c.getEncryptedAccessToken()))
            .orElse(null);

        GitHubIntegrationClient.PullRequestDiffPayload diffPayload = gitHubClient.fetchPullRequestDiff(
            repo.getFullName(),
            pr.getPrNumber(),
            githubToken
        );

        int maxDiffChars = Math.max(2000, appProperties.getAi().getMaxDiffChars());
        DiffAssembly assembled = assembleSanitizedDiff(diffPayload, pr.getDescription(), maxDiffChars);

        if (!StringUtils.hasText(assembled.sanitizedDiff())) {
            throw new BadRequestException("No text code diffs are available on GitHub for PR #" + pr.getPrNumber());
        }

        List<String> focusAreas = request != null && request.focusAreas() != null ? request.focusAreas() : List.of();
        AiProviderClient.AiReviewAnalysisResult analysis = aiProviderClient.analyzePullRequestDiff(
            new AiProviderClient.AiReviewPromptContext(
                repo.getFullName(),
                pr.getPrNumber(),
                diffPayload.title(),
                diffPayload.sourceBranch(),
                diffPayload.targetBranch(),
                assembled.sanitizedDescription(),
                assembled.sanitizedDiff(),
                focusAreas
            )
        );

        AiCodeReview review = new AiCodeReview();
        review.setProject(project);
        review.setRepository(repo);
        review.setPullRequest(pr);
        review.setRequestedBy(actor);
        review.setPrNumber(pr.getPrNumber());
        review.setPrTitle(pr.getTitle());
        review.setProvider(aiProviderClient.getProviderName());
        review.setModel(aiProviderClient.getModelName());
        review.setStatus(AiReviewStatus.COMPLETED);
        review.setAdvisoryNotice(ADVISORY_NOTICE);
        review.setSummary(analysis.summary());
        review.setFilesAnalyzed(assembled.filesIncluded());
        review.setSecretsRedacted(assembled.redactionCount());
        review.setDiffTruncated(assembled.truncated());

        int critical = 0;
        int high = 0;
        int medium = 0;
        int low = 0;
        List<AiProviderClient.AiFindingDraft> drafts = analysis.findings() != null ? analysis.findings() : List.of();
        for (AiProviderClient.AiFindingDraft draft : drafts) {
            AiReviewFinding finding = new AiReviewFinding();
            finding.setReview(review);
            finding.setSeverity(draft.severity());
            finding.setCategory(draft.category());
            finding.setTitle(draft.title());
            finding.setDescription(draft.description());
            finding.setFilePath(draft.filePath());
            finding.setLineReference(draft.lineReference());
            finding.setSuggestion(draft.suggestion());
            review.getFindings().add(finding);

            switch (draft.severity()) {
                case CRITICAL -> critical++;
                case HIGH -> high++;
                case MEDIUM -> medium++;
                case LOW, INFORMATIONAL -> low++;
            }
        }
        review.setFindingsCount(review.getFindings().size());
        review.setCriticalCount(critical);
        review.setHighCount(high);
        review.setMediumCount(medium);
        review.setLowCount(low);

        AiCodeReview saved = reviewRepository.save(review);
        activityLogService.record(
            project,
            actor,
            "AI_CODE_REVIEW",
            saved.getId(),
            "AI_REVIEW_COMPLETED",
            "Completed advisory AI review for " + repo.getFullName() + " PR #" + pr.getPrNumber()
                + " (" + saved.getFindingsCount() + " findings, " + saved.getSecretsRedacted() + " secrets redacted)",
            null
        );

        return toResponse(saved, null);
    }

    @Transactional(readOnly = true)
    public PagedResponse<AiReviewResponse> getReviewHistory(Long projectId, Long pullRequestId, Pageable pageable) {
        if (projectId != null) {
            Project project = projectService.findProjectOrThrow(projectId);
            projectService.verifyProjectMemberAccess(project);
        }
        List<Long> accessibleIds = projectService.getAccessibleProjectIdsForCurrentUser();
        if (accessibleIds != null && accessibleIds.isEmpty()) {
            return emptyPage(pageable);
        }
        boolean filterByProjects = accessibleIds != null;
        Collection<Long> idsParam = filterByProjects ? accessibleIds : List.of(-1L);

        Page<AiCodeReview> page = reviewRepository.findFiltered(filterByProjects, idsParam, projectId, pullRequestId, pageable);
        return PagedResponse.from(page, review -> toSummaryResponse(review));
    }

    @Transactional(readOnly = true)
    public AiReviewResponse getReviewById(Long id, CodeIssueSeverity severityFilter) {
        AiCodeReview review = reviewRepository.findDetailedById(id)
            .orElseThrow(() -> new ResourceNotFoundException("AI code review not found with id: " + id));
        projectService.verifyProjectMemberAccess(review.getProject());
        return toResponse(review, severityFilter);
    }

    @Transactional
    public AiReviewFindingResponse updateFindingStatus(Long findingId, AiFindingStatusUpdateRequest request) {
        AiReviewFinding finding = findingRepository.findDetailedById(findingId)
            .orElseThrow(() -> new ResourceNotFoundException("AI review finding not found with id: " + findingId));
        Project project = finding.getReview().getProject();
        projectService.verifyProjectMemberAccess(project);

        User actor = userService.findUserOrThrow(SecurityUtils.getCurrentUserId());
        finding.setStatus(request.status());
        finding.setReviewedBy(actor);
        finding.setReviewedAt(Instant.now());
        AiReviewFinding saved = findingRepository.save(finding);

        activityLogService.record(
            project,
            actor,
            "AI_REVIEW_FINDING",
            saved.getId(),
            "AI_FINDING_" + request.status().name(),
            "Marked AI finding '" + saved.getTitle() + "' as " + request.status().name(),
            null
        );
        return toFindingResponse(saved);
    }

    private DiffAssembly assembleSanitizedDiff(GitHubIntegrationClient.PullRequestDiffPayload payload, String fallbackDesc, int maxDiffChars) {
        String rawDesc = StringUtils.hasText(payload.description()) ? payload.description() : fallbackDesc;
        SecretRedactor.RedactionResult descRedaction = secretRedactor.redact(rawDesc);

        StringBuilder rawDiff = new StringBuilder();
        int filesIncluded = 0;
        boolean truncated = false;

        List<GitHubIntegrationClient.PullRequestDiffFile> files = payload.files() != null ? payload.files() : List.of();
        for (GitHubIntegrationClient.PullRequestDiffFile file : files) {
            if (!StringUtils.hasText(file.patch())) {
                continue;
            }
            String block = "=== File: " + file.filename() + " (" + file.status() + ", +" + file.additions() + "/-" + file.deletions() + ") ===\n"
                + file.patch() + "\n\n";
            if (rawDiff.length() + block.length() > maxDiffChars) {
                int remaining = maxDiffChars - rawDiff.length();
                if (remaining > 120) {
                    rawDiff.append(block, 0, remaining).append("\n...[DIFF TRUNCATED]...\n");
                    filesIncluded++;
                }
                truncated = true;
                break;
            }
            rawDiff.append(block);
            filesIncluded++;
        }

        SecretRedactor.RedactionResult diffRedaction = secretRedactor.redact(rawDiff.toString());
        return new DiffAssembly(
            descRedaction.sanitizedText(),
            diffRedaction.sanitizedText(),
            filesIncluded,
            descRedaction.redactionCount() + diffRedaction.redactionCount(),
            truncated
        );
    }

    private void enforceHourlyRateLimit(Long userId) {
        int maxPerHour = Math.max(1, appProperties.getAi().getMaxRequestsPerHour());
        Instant now = Instant.now();
        Instant cutoff = now.minusSeconds(3600);
        Deque<Instant> timestamps = requestTimestampsByUser.computeIfAbsent(userId, ignored -> new ArrayDeque<>());
        synchronized (timestamps) {
            while (!timestamps.isEmpty() && timestamps.peekFirst().isBefore(cutoff)) {
                timestamps.pollFirst();
            }
            if (timestamps.size() >= maxPerHour) {
                throw new TooManyRequestsException("AI review request limit reached (" + maxPerHour + "/hour). Please try again later.");
            }
            timestamps.addLast(now);
        }
    }

    private AiReviewResponse toSummaryResponse(AiCodeReview review) {
        return new AiReviewResponse(
            review.getId(),
            review.getProject().getId(),
            review.getProject().getProjectKey(),
            review.getRepository().getId(),
            review.getRepository().getFullName(),
            review.getPullRequest().getId(),
            review.getPrNumber(),
            review.getPrTitle(),
            review.getRequestedBy() != null ? review.getRequestedBy().getId() : null,
            review.getRequestedBy() != null ? review.getRequestedBy().getUsername() : null,
            review.getProvider(),
            review.getModel(),
            review.getStatus(),
            review.getAdvisoryNotice(),
            review.getSummary(),
            review.getFilesAnalyzed(),
            review.getFindingsCount(),
            review.getCriticalCount(),
            review.getHighCount(),
            review.getMediumCount(),
            review.getLowCount(),
            review.getSecretsRedacted(),
            review.isDiffTruncated(),
            review.getErrorMessage(),
            review.getCreatedAt(),
            List.of()
        );
    }

    private AiReviewResponse toResponse(AiCodeReview review, CodeIssueSeverity severityFilter) {
        List<AiReviewFindingResponse> findingDtos = review.getFindings().stream()
            .filter(f -> severityFilter == null || f.getSeverity() == severityFilter)
            .map(this::toFindingResponse)
            .toList();
        return new AiReviewResponse(
            review.getId(),
            review.getProject().getId(),
            review.getProject().getProjectKey(),
            review.getRepository().getId(),
            review.getRepository().getFullName(),
            review.getPullRequest().getId(),
            review.getPrNumber(),
            review.getPrTitle(),
            review.getRequestedBy() != null ? review.getRequestedBy().getId() : null,
            review.getRequestedBy() != null ? review.getRequestedBy().getUsername() : null,
            review.getProvider(),
            review.getModel(),
            review.getStatus(),
            review.getAdvisoryNotice(),
            review.getSummary(),
            review.getFilesAnalyzed(),
            review.getFindingsCount(),
            review.getCriticalCount(),
            review.getHighCount(),
            review.getMediumCount(),
            review.getLowCount(),
            review.getSecretsRedacted(),
            review.isDiffTruncated(),
            review.getErrorMessage(),
            review.getCreatedAt(),
            findingDtos
        );
    }

    private AiReviewFindingResponse toFindingResponse(AiReviewFinding f) {
        return new AiReviewFindingResponse(
            f.getId(),
            f.getReview().getId(),
            f.getSeverity(),
            f.getCategory(),
            f.getStatus(),
            f.getTitle(),
            f.getDescription(),
            f.getFilePath(),
            f.getLineReference(),
            f.getSuggestion(),
            f.getReviewedBy() != null ? f.getReviewedBy().getId() : null,
            f.getReviewedBy() != null ? f.getReviewedBy().getUsername() : null,
            f.getReviewedAt()
        );
    }

    private <T> PagedResponse<T> emptyPage(Pageable pageable) {
        return new PagedResponse<>(List.of(), pageable.getPageNumber(), pageable.getPageSize(), 0, 0, true, true);
    }

    private record DiffAssembly(String sanitizedDescription, String sanitizedDiff, int filesIncluded, int redactionCount, boolean truncated) {}
}
