package com.devpulse.service;

import com.devpulse.config.AppProperties;
import com.devpulse.dto.request.AiFindingStatusUpdateRequest;
import com.devpulse.dto.request.AiReviewTriggerRequest;
import com.devpulse.dto.response.AiReviewConfigResponse;
import com.devpulse.dto.response.AiReviewFindingResponse;
import com.devpulse.dto.response.AiReviewResponse;
import com.devpulse.entity.*;
import com.devpulse.entity.enums.*;
import com.devpulse.exception.AiProviderUnavailableException;
import com.devpulse.exception.ExternalIntegrationException;
import com.devpulse.exception.ForbiddenOperationException;
import com.devpulse.exception.TooManyRequestsException;
import com.devpulse.integration.GitHubIntegrationClient;
import com.devpulse.integration.ai.AiProviderClient;
import com.devpulse.integration.ai.OpenAiCompatibleAiClient;
import com.devpulse.integration.ai.SecretRedactor;
import com.devpulse.repository.AiCodeReviewRepository;
import com.devpulse.repository.AiReviewFindingRepository;
import com.devpulse.repository.GitHubConnectionRepository;
import com.devpulse.repository.PullRequestRepository;
import com.devpulse.security.CustomUserDetails;
import com.devpulse.security.TokenEncryptionService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.client.ClientHttpResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;

import java.net.SocketTimeoutException;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.*;

@ExtendWith(MockitoExtension.class)
class AiCodeReviewAndSecretRedactorTest {

    @Mock private AiCodeReviewRepository reviewRepository;
    @Mock private AiReviewFindingRepository findingRepository;
    @Mock private PullRequestRepository pullRequestRepository;
    @Mock private GitHubConnectionRepository gitHubConnectionRepository;
    @Mock private TokenEncryptionService tokenEncryptionService;
    @Mock private GitHubIntegrationClient gitHubClient;
    @Mock private AiProviderClient aiProviderClient;
    @Mock private ProjectService projectService;
    @Mock private UserService userService;
    @Mock private ActivityLogService activityLogService;

    private AppProperties appProperties;
    private SecretRedactor secretRedactor;
    private AiCodeReviewService service;
    private User user;
    private Project project;
    private Repository repo;
    private PullRequest pr;

    @BeforeEach
    void setUp() {
        appProperties = new AppProperties();
        appProperties.getAi().setEnabled(true);
        appProperties.getAi().setProvider("openai-compatible");
        appProperties.getAi().setModel("gpt-4o-mini");
        appProperties.getAi().setBaseUrl("https://api.example.test/v1");
        appProperties.getAi().setMaxDiffChars(16000);
        appProperties.getAi().setMaxRequestsPerHour(2);

        secretRedactor = new SecretRedactor();
        service = new AiCodeReviewService(
            reviewRepository,
            findingRepository,
            pullRequestRepository,
            gitHubConnectionRepository,
            tokenEncryptionService,
            gitHubClient,
            aiProviderClient,
            secretRedactor,
            projectService,
            userService,
            activityLogService,
            appProperties
        );

        user = new User();
        user.setId(5L);
        user.setUsername("dev.one");
        user.setEmail("dev@devpulse.io");
        user.setFullName("Dev One");
        user.setPasswordHash("x");
        user.setActive(true);
        user.setRoles(Set.of(new Role(RoleName.DEVELOPER, "Developer")));

        project = new Project();
        project.setId(20L);
        project.setProjectKey("DP");
        project.setName("DevPulse");

        repo = new Repository();
        repo.setId(30L);
        repo.setProject(project);
        repo.setName("backend");
        repo.setFullName("acme/backend");

        pr = new PullRequest();
        pr.setId(40L);
        pr.setRepository(repo);
        pr.setPrNumber(17);
        pr.setTitle("Harden auth endpoint");
        pr.setSourceBranch("feat/auth");
        pr.setTargetBranch("main");

        CustomUserDetails principal = new CustomUserDetails(user);
        SecurityContextHolder.getContext().setAuthentication(
            new UsernamePasswordAuthenticationToken(principal, null, principal.getAuthorities())
        );
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void secretRedactor_ShouldMaskTokensPasswordsKeysAndPreserveSafeCode() {
        String raw = """
            +String ghToken = "ghp_1234567890abcdefghij123456";
            +String aws = "AKIAIOSFODNN7EXAMPLE";
            +String db = "postgres://admin:SuperSecret99@db.internal:5432/app";
            +API_KEY=my-live-key-value-987654
            +int retries = 3;
            """;

        SecretRedactor.RedactionResult result = secretRedactor.redact(raw);
        assertFalse(result.sanitizedText().contains("ghp_1234567890"));
        assertFalse(result.sanitizedText().contains("AKIAIOSFODNN7EXAMPLE"));
        assertFalse(result.sanitizedText().contains("SuperSecret99"));
        assertFalse(result.sanitizedText().contains("my-live-key-value-987654"));
        assertTrue(result.sanitizedText().contains("[REDACTED_SECRET]"));
        assertTrue(result.sanitizedText().contains("int retries = 3;"));
        assertTrue(result.redactionCount() >= 4);
    }

    @Test
    void getConfigStatus_ShouldReportUnavailableWhenKeyUnsetAndNeverExposeSecrets() {
        when(aiProviderClient.isConfigured()).thenReturn(false);
        when(aiProviderClient.getProviderName()).thenReturn("openai-compatible");
        when(aiProviderClient.getModelName()).thenReturn("gpt-4o-mini");

        AiReviewConfigResponse cfg = service.getConfigStatus();
        assertTrue(cfg.enabled());
        assertFalse(cfg.configured());
        assertTrue(cfg.statusMessage().contains("AI_API_KEY"));
    }

    @Test
    void triggerReview_WhenAiUnconfigured_ShouldThrowUnavailableWithoutCallingGitHub() {
        when(pullRequestRepository.findById(40L)).thenReturn(Optional.of(pr));
        when(aiProviderClient.isConfigured()).thenReturn(false);

        assertThrows(AiProviderUnavailableException.class,
            () -> service.triggerPullRequestReview(40L, new AiReviewTriggerRequest(List.of())));
        verifyNoInteractions(gitHubClient);
    }

    @Test
    void triggerReview_ForUnauthorizedProjectMember_ShouldThrowForbidden() {
        when(pullRequestRepository.findById(40L)).thenReturn(Optional.of(pr));
        doThrow(new ForbiddenOperationException("Denied")).when(projectService).verifyProjectMemberAccess(project);

        assertThrows(ForbiddenOperationException.class,
            () -> service.triggerPullRequestReview(40L, null));
        verifyNoInteractions(aiProviderClient);
    }

    @Test
    void triggerReview_ShouldRedactSecretsStoreFindingsAndEnforceRateLimit() {
        when(pullRequestRepository.findById(40L)).thenReturn(Optional.of(pr));
        when(aiProviderClient.isConfigured()).thenReturn(true);
        when(aiProviderClient.getProviderName()).thenReturn("openai-compatible");
        when(aiProviderClient.getModelName()).thenReturn("gpt-4o-mini");
        when(userService.findUserOrThrow(5L)).thenReturn(user);
        when(gitHubConnectionRepository.findByUserId(5L)).thenReturn(Optional.empty());
        when(gitHubClient.fetchPullRequestDiff("acme/backend", 17, null)).thenReturn(
            new GitHubIntegrationClient.PullRequestDiffPayload(
                17,
                "Harden auth endpoint",
                "Uses token Bearer eyJhbGciOiJIUzI1NiJ9.payload123456.signature1234",
                "feat/auth",
                "main",
                List.of(new GitHubIntegrationClient.PullRequestDiffFile(
                    "src/Auth.java",
                    "modified",
                    10,
                    2,
                    "+String secret = \"sk-proj-abcdefghijklmnopqrstuvwxyz12\";\n+if (user == null) return;"
                ))
            )
        );
        when(aiProviderClient.analyzePullRequestDiff(any())).thenReturn(
            new AiProviderClient.AiReviewAnalysisResult(
                "Detected hardcoded secret pattern and missing null guard.",
                List.of(new AiProviderClient.AiFindingDraft(
                    CodeIssueSeverity.CRITICAL,
                    AiFindingCategory.SECURITY_VULNERABILITY,
                    "Hardcoded secret literal",
                    "Credentials should be loaded from environment variables.",
                    "src/Auth.java",
                    "L1",
                    "Move credential into environment configuration."
                ))
            )
        );
        when(reviewRepository.save(any(AiCodeReview.class))).thenAnswer(inv -> {
            AiCodeReview saved = inv.getArgument(0);
            saved.setId(99L);
            return saved;
        });

        AiReviewResponse res = service.triggerPullRequestReview(40L, new AiReviewTriggerRequest(List.of("Security")));

        ArgumentCaptor<AiProviderClient.AiReviewPromptContext> promptCaptor =
            ArgumentCaptor.forClass(AiProviderClient.AiReviewPromptContext.class);
        verify(aiProviderClient).analyzePullRequestDiff(promptCaptor.capture());
        String sentDiff = promptCaptor.getValue().sanitizedDiff();
        assertFalse(sentDiff.contains("sk-proj-abcdefghijklmnopqrstuvwxyz12"));
        assertTrue(sentDiff.contains("[REDACTED_SECRET]"));

        assertEquals(99L, res.id());
        assertEquals(1, res.findingsCount());
        assertEquals(1, res.criticalCount());
        assertTrue(res.secretsRedacted() >= 2);
        assertTrue(res.advisoryNotice().contains("Advisory"));

        // Rate limit check (maxRequestsPerHour=2)
        service.triggerPullRequestReview(40L, null);
        assertThrows(TooManyRequestsException.class, () -> service.triggerPullRequestReview(40L, null));
    }

    @Test
    void updateFindingStatus_ShouldTransitionStatusAndAudit() {
        AiCodeReview review = new AiCodeReview();
        review.setId(99L);
        review.setProject(project);
        AiReviewFinding finding = new AiReviewFinding();
        finding.setId(501L);
        finding.setReview(review);
        finding.setSeverity(CodeIssueSeverity.HIGH);
        finding.setCategory(AiFindingCategory.BUG);
        finding.setTitle("Null dereference");
        finding.setDescription("Potential NPE");
        finding.setSuggestion("Add null check");

        when(findingRepository.findDetailedById(501L)).thenReturn(Optional.of(finding));
        when(userService.findUserOrThrow(5L)).thenReturn(user);
        when(findingRepository.save(any(AiReviewFinding.class))).thenAnswer(inv -> inv.getArgument(0));

        AiReviewFindingResponse updated = service.updateFindingStatus(
            501L, new AiFindingStatusUpdateRequest(AiFindingStatus.REVIEWED)
        );
        assertEquals(AiFindingStatus.REVIEWED, updated.status());
        assertEquals("dev.one", updated.reviewedByUsername());
        verify(activityLogService).record(eq(project), eq(user), eq("AI_REVIEW_FINDING"), eq(501L), eq("AI_FINDING_REVIEWED"), any(), isNull());
    }

    @Test
    void openAiCompatibleClient_ShouldHandle429TimeoutsAndValidStructuredJson() {
        AppProperties props = new AppProperties();
        props.getAi().setEnabled(true);
        props.getAi().setApiKey("test-key-never-logged");
        props.getAi().setBaseUrl("https://ai.local/v1");
        props.getAi().setModel("gpt-4o-mini");

        RestClient.Builder builder = RestClient.builder().baseUrl("https://ai.local/v1");
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        OpenAiCompatibleAiClient client = new OpenAiCompatibleAiClient(builder.build(), props, new ObjectMapper());

        AiProviderClient.AiReviewPromptContext ctx = new AiProviderClient.AiReviewPromptContext(
            "acme/backend", 1, "PR title", "feat", "main", "desc", "+code", List.of()
        );

        // 1. Valid structured JSON response
        String apiResponse = """
            {"choices":[{"message":{"content":"{\\"summary\\":\\"Looks solid overall.\\",\\"findings\\":[{\\"severity\\":\\"HIGH\\",\\"category\\":\\"PERFORMANCE\\",\\"title\\":\\"N+1 query\\",\\"description\\":\\"Loop queries repo\\",\\"filePath\\":\\"Repo.java\\",\\"lineReference\\":\\"L22\\",\\"suggestion\\":\\"Use EntityGraph\\"}]}"}}]}
            """;
        server.expect(requestTo("https://ai.local/v1/chat/completions"))
            .andExpect(method(HttpMethod.POST))
            .andRespond(withSuccess(apiResponse, MediaType.APPLICATION_JSON));

        AiProviderClient.AiReviewAnalysisResult ok = client.analyzePullRequestDiff(ctx);
        assertEquals("Looks solid overall.", ok.summary());
        assertEquals(1, ok.findings().size());
        assertEquals(CodeIssueSeverity.HIGH, ok.findings().get(0).severity());
        assertEquals(AiFindingCategory.PERFORMANCE, ok.findings().get(0).category());
        server.verify();

        // 2. HTTP 429 rate limit
        server.reset();
        server.expect(requestTo("https://ai.local/v1/chat/completions"))
            .andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS));
        assertThrows(TooManyRequestsException.class, () -> client.analyzePullRequestDiff(ctx));
        server.verify();

        // 3. Timeout simulated via ResourceAccessException(SocketTimeoutException)
        server.reset();
        server.expect(requestTo("https://ai.local/v1/chat/completions"))
            .andRespond(req -> { throw new ResourceAccessException("Read timed out", new SocketTimeoutException("Read timed out")); });
        assertThrows(AiProviderUnavailableException.class, () -> client.analyzePullRequestDiff(ctx));

        // 4. Malformed non-JSON content
        server.reset();
        server.expect(requestTo("https://ai.local/v1/chat/completions"))
            .andRespond(withSuccess("{\"choices\":[{\"message\":{\"content\":\"not-valid-json\"}}]}", MediaType.APPLICATION_JSON));
        assertThrows(ExternalIntegrationException.class, () -> client.analyzePullRequestDiff(ctx));
    }
}
