package com.devpulse.integration;

import com.devpulse.config.AppProperties;
import com.devpulse.dto.response.GitHubRemoteRepoPageResponse;
import com.devpulse.entity.GitHubRateLimitState;
import com.devpulse.entity.enums.IssueStatus;
import com.devpulse.entity.enums.PullRequestState;
import com.devpulse.exception.BadRequestException;
import com.devpulse.exception.ExternalIntegrationException;
import com.devpulse.exception.GitHubPartialSyncException;
import com.devpulse.exception.GitHubRateLimitException;
import com.devpulse.exception.GitHubUnauthorizedException;
import com.devpulse.repository.GitHubRateLimitStateRepository;
import com.fasterxml.jackson.databind.JsonNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.StringUtils;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.util.UriUtils;

import javax.net.ssl.SSLException;
import java.net.SocketTimeoutException;
import java.net.http.HttpTimeoutException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Consumer;

@Component
public class GitHubIntegrationClient {

    private static final Logger log = LoggerFactory.getLogger(GitHubIntegrationClient.class);
    private static final String ANONYMOUS_SCOPE = "anon";
    private static final int PER_PAGE = 100;
    private static final int MAX_COMMIT_DETAIL_FETCHES = 15;
    private static final int MAX_PR_DETAIL_FETCHES = 15;

    private final RestClient apiRestClient;
    private final RestClient oauthRestClient;
    private final AppProperties appProperties;
    private final GitHubRateLimitStateRepository rateLimitStateRepository;
    private final TransactionTemplate requiresNewTx;
    private final Map<String, ScopeQuotaSnapshot> quotaByScope = new ConcurrentHashMap<>();

    public GitHubIntegrationClient(RestClient.Builder restClientBuilder, AppProperties appProperties) {
        this(restClientBuilder, appProperties, null, null);
    }

    @Autowired
    public GitHubIntegrationClient(
            RestClient.Builder restClientBuilder,
            AppProperties appProperties,
            GitHubRateLimitStateRepository rateLimitStateRepository,
            PlatformTransactionManager transactionManager
    ) {
        this.appProperties = appProperties;
        this.rateLimitStateRepository = rateLimitStateRepository;
        if (transactionManager != null) {
            TransactionTemplate template = new TransactionTemplate(transactionManager);
            template.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
            this.requiresNewTx = template;
        } else {
            this.requiresNewTx = null;
        }
        this.apiRestClient = restClientBuilder
            .baseUrl(appProperties.getGithub().getApiBaseUrl())
            .defaultHeader(HttpHeaders.ACCEPT, "application/vnd.github+json")
            .defaultHeader(HttpHeaders.USER_AGENT, "DevPulse-Backend/1.0")
            .build();
        this.oauthRestClient = restClientBuilder
            .baseUrl(appProperties.getGithub().getOauthBaseUrl())
            .defaultHeader(HttpHeaders.ACCEPT, MediaType.APPLICATION_JSON_VALUE)
            .defaultHeader(HttpHeaders.USER_AGENT, "DevPulse-Backend/1.0")
            .build();
    }

    public GitHubSyncSnapshot fetchRepositorySnapshot(String fullName) {
        return fetchRepositorySnapshot(fullName, null);
    }

    public GitHubSyncSnapshot fetchRepositorySnapshot(String fullName, String userAccessToken) {
        return fetchRepositorySnapshot(fullName, userAccessToken, GitHubSyncCursor.empty(), null);
    }

    public GitHubSyncSnapshot fetchRepositorySnapshot(
            String fullName,
            String userAccessToken,
            GitHubSyncCursor cursor,
            Consumer<String> progressCallback
    ) {
        GitHubSyncCursor effectiveCursor = cursor != null ? cursor : GitHubSyncCursor.empty();
        String effectiveToken = resolveToken(userAccessToken);
        assertQuotaAvailable(effectiveToken);

        String ownerLogin = null;
        String defaultBranch = "main";
        String primaryLanguage = null;
        String description = null;
        boolean isPrivate = false;
        int starsCount = 0;
        int forksCount = 0;
        int openIssuesCount = 0;

        boolean metadataSucceeded = false;
        boolean branchesSucceeded = false;
        boolean commitsSucceeded = false;
        boolean pullRequestsSucceeded = false;
        boolean issuesSucceeded = false;

        List<String> branchNames = List.of();
        List<GitHubSyncSnapshot.GitHubCommitData> commits = List.of();
        List<GitHubSyncSnapshot.GitHubPullRequestData> pullRequests = List.of();
        List<GitHubSyncSnapshot.GitHubIssueData> issues = List.of();
        Instant maxCommitAt = null;
        Instant maxPrUpdatedAt = null;
        Instant maxIssueUpdatedAt = null;

        try {
            reportProgress(progressCallback, "Fetching repository metadata");
            JsonNode repoNode = getJson("/repos/" + fullName, effectiveToken);
            if (repoNode == null || repoNode.isNull()) {
                throw new ExternalIntegrationException("GitHub repository not found: " + fullName);
            }
            ownerLogin = nullableText(repoNode.path("owner").path("login"));
            defaultBranch = repoNode.path("default_branch").asText("main");
            primaryLanguage = nullableText(repoNode.path("language"));
            description = truncate(nullableText(repoNode.path("description")), 500);
            isPrivate = repoNode.path("private").asBoolean(false);
            starsCount = repoNode.path("stargazers_count").asInt(0);
            forksCount = repoNode.path("forks_count").asInt(0);
            openIssuesCount = repoNode.path("open_issues_count").asInt(0);
            metadataSucceeded = true;

            int maxPages = Math.max(1, appProperties.getGithub().getMaxSyncPages());

            reportProgress(progressCallback, "Fetching branches");
            branchNames = fetchBranches(fullName, effectiveToken, maxPages);
            branchesSucceeded = true;

            reportProgress(progressCallback, "Fetching commits");
            StageListResult<GitHubSyncSnapshot.GitHubCommitData> commitRes =
                fetchCommitsPaginated(fullName, effectiveToken, maxPages, effectiveCursor);
            commits = commitRes.items();
            maxCommitAt = commitRes.maxCursorAt();
            commitsSucceeded = true;

            reportProgress(progressCallback, "Fetching pull requests");
            StageListResult<GitHubSyncSnapshot.GitHubPullRequestData> prRes =
                fetchPullRequestsPaginated(fullName, effectiveToken, maxPages, effectiveCursor);
            pullRequests = prRes.items();
            maxPrUpdatedAt = prRes.maxCursorAt();
            pullRequestsSucceeded = true;

            reportProgress(progressCallback, "Fetching issues");
            StageListResult<GitHubSyncSnapshot.GitHubIssueData> issueRes =
                fetchIssuesPaginated(fullName, effectiveToken, maxPages, effectiveCursor);
            issues = issueRes.items();
            maxIssueUpdatedAt = issueRes.maxCursorAt();
            issuesSucceeded = true;

            return new GitHubSyncSnapshot(
                ownerLogin,
                defaultBranch,
                primaryLanguage,
                description,
                isPrivate,
                starsCount,
                forksCount,
                openIssuesCount,
                branchNames.size(),
                branchNames,
                commits,
                pullRequests,
                issues,
                getLastRateLimit(userAccessToken),
                new GitHubSyncSnapshot.StageSyncOutcome(
                    metadataSucceeded,
                    branchesSucceeded,
                    commitsSucceeded,
                    pullRequestsSucceeded,
                    issuesSucceeded,
                    maxCommitAt,
                    maxPrUpdatedAt,
                    maxIssueUpdatedAt
                )
            );
        } catch (ExternalIntegrationException ex) {
            if (commitsSucceeded || pullRequestsSucceeded) {
                GitHubSyncSnapshot partialSnapshot = new GitHubSyncSnapshot(
                    ownerLogin,
                    defaultBranch,
                    primaryLanguage,
                    description,
                    isPrivate,
                    starsCount,
                    forksCount,
                    openIssuesCount,
                    branchNames.size(),
                    branchNames,
                    commitsSucceeded ? commits : List.of(),
                    pullRequestsSucceeded ? pullRequests : List.of(),
                    List.of(),
                    getLastRateLimit(userAccessToken),
                    new GitHubSyncSnapshot.StageSyncOutcome(
                        metadataSucceeded,
                        branchesSucceeded,
                        commitsSucceeded,
                        pullRequestsSucceeded,
                        false,
                        commitsSucceeded ? maxCommitAt : null,
                        pullRequestsSucceeded ? maxPrUpdatedAt : null,
                        null
                    )
                );
                Instant retryAt = ex instanceof GitHubRateLimitException rle ? rle.getRetryAt() : null;
                boolean rateLimited = ex instanceof GitHubRateLimitException;
                boolean unauthorized = ex instanceof GitHubUnauthorizedException;
                throw new GitHubPartialSyncException(
                    ex.getMessage(),
                    partialSnapshot,
                    retryAt,
                    rateLimited,
                    unauthorized,
                    ex
                );
            }
            throw ex;
        } catch (RestClientException ex) {
            ExternalIntegrationException translated = translateTransportException("Failed to sync repository from GitHub API", ex);
            if (commitsSucceeded || pullRequestsSucceeded) {
                GitHubSyncSnapshot partialSnapshot = new GitHubSyncSnapshot(
                    ownerLogin,
                    defaultBranch,
                    primaryLanguage,
                    description,
                    isPrivate,
                    starsCount,
                    forksCount,
                    openIssuesCount,
                    branchNames.size(),
                    branchNames,
                    commitsSucceeded ? commits : List.of(),
                    pullRequestsSucceeded ? pullRequests : List.of(),
                    List.of(),
                    getLastRateLimit(userAccessToken),
                    new GitHubSyncSnapshot.StageSyncOutcome(
                        metadataSucceeded,
                        branchesSucceeded,
                        commitsSucceeded,
                        pullRequestsSucceeded,
                        false,
                        commitsSucceeded ? maxCommitAt : null,
                        pullRequestsSucceeded ? maxPrUpdatedAt : null,
                        null
                    )
                );
                throw new GitHubPartialSyncException(
                    translated.getMessage(), partialSnapshot, null, false, false, translated
                );
            }
            throw translated;
        }
    }

    public PullRequestDiffPayload fetchPullRequestDiff(String fullName, int prNumber, String userAccessToken) {
        String effectiveToken = resolveToken(userAccessToken);
        assertQuotaAvailable(effectiveToken);
        try {
            JsonNode prNode = getJson("/repos/" + fullName + "/pulls/" + prNumber, effectiveToken);
            if (prNode == null || prNode.isNull()) {
                throw new ExternalIntegrationException("GitHub pull request #" + prNumber + " not found in " + fullName);
            }
            JsonNode filesNode = getJson("/repos/" + fullName + "/pulls/" + prNumber + "/files?per_page=100", effectiveToken);
            List<PullRequestDiffFile> files = new ArrayList<>();
            if (filesNode != null && filesNode.isArray()) {
                for (JsonNode file : filesNode) {
                    files.add(new PullRequestDiffFile(
                        file.path("filename").asText(),
                        file.path("status").asText("modified"),
                        file.path("additions").asInt(0),
                        file.path("deletions").asInt(0),
                        nullableText(file.path("patch"))
                    ));
                }
            }
            return new PullRequestDiffPayload(
                prNumber,
                prNode.path("title").asText("PR #" + prNumber),
                truncate(nullableText(prNode.path("body")), 2000),
                prNode.path("head").path("ref").asText("unknown"),
                prNode.path("base").path("ref").asText("main"),
                files
            );
        } catch (ExternalIntegrationException ex) {
            throw ex;
        } catch (RestClientException ex) {
            throw translateTransportException("Failed to fetch pull request diff from GitHub API", ex);
        }
    }

    public OAuthTokenExchangeResult exchangeCodeForToken(String code) {
        String clientId = appProperties.getGithub().getClientId();
        String clientSecret = appProperties.getGithub().getClientSecret();
        if (!StringUtils.hasText(clientId) || !StringUtils.hasText(clientSecret)) {
            throw new BadRequestException("GitHub OAuth is not configured on the backend (GITHUB_CLIENT_ID / GITHUB_CLIENT_SECRET)");
        }
        try {
            Map<String, String> payload = Map.of(
                "client_id", clientId,
                "client_secret", clientSecret,
                "code", code,
                "redirect_uri", appProperties.getGithub().getRedirectUri()
            );
            JsonNode response = oauthRestClient.post()
                .uri("/login/oauth/access_token")
                .contentType(MediaType.APPLICATION_JSON)
                .body(payload)
                .retrieve()
                .body(JsonNode.class);

            if (response == null || !StringUtils.hasText(response.path("access_token").asText(null))) {
                String errDesc = response != null ? response.path("error_description").asText("OAuth exchange failed") : "Empty response";
                throw new ExternalIntegrationException("GitHub OAuth token exchange failed: " + truncate(errDesc, 200));
            }
            return new OAuthTokenExchangeResult(
                response.path("access_token").asText(),
                response.path("scope").asText("")
            );
        } catch (ExternalIntegrationException ex) {
            throw ex;
        } catch (RestClientException ex) {
            throw translateTransportException("Failed to communicate with GitHub OAuth endpoint", ex);
        }
    }

    public GitHubUserProfile fetchAuthenticatedUser(String accessToken) {
        JsonNode user = getJson("/user", accessToken);
        if (user == null || user.path("id").asLong(0) == 0) {
            throw new ExternalIntegrationException("Failed to retrieve authenticated GitHub profile");
        }
        return new GitHubUserProfile(
            user.path("id").asLong(),
            user.path("login").asText(),
            nullableText(user.path("avatar_url"))
        );
    }

    public GitHubRemoteRepoPageResponse fetchRemoteRepositories(
            String userAccessToken,
            String query,
            int page,
            int perPage,
            Set<String> alreadyImportedFullNames
    ) {
        int safePage = Math.max(1, page);
        int safePerPage = Math.min(Math.max(1, perPage), 50);
        String effectiveToken = resolveToken(userAccessToken);
        assertQuotaAvailable(effectiveToken);

        List<GitHubRemoteRepoPageResponse.GitHubRemoteRepoItem> items = new ArrayList<>();
        boolean hasNext = false;

        if (StringUtils.hasText(query)) {
            String encodedQuery = UriUtils.encode(query.trim(), StandardCharsets.UTF_8);
            ResponseEntity<JsonNode> entity = getJsonEntity(
                "/search/repositories?q=" + encodedQuery + "&sort=updated&page=" + safePage + "&per_page=" + safePerPage,
                effectiveToken
            );
            hasNext = hasNextPage(entity.getHeaders());
            JsonNode itemsNode = entity.getBody() != null ? entity.getBody().path("items") : null;
            if (itemsNode != null && itemsNode.isArray()) {
                for (JsonNode repo : itemsNode) {
                    items.add(toRemoteRepoItem(repo, alreadyImportedFullNames));
                }
            }
        } else if (StringUtils.hasText(userAccessToken)) {
            ResponseEntity<JsonNode> entity = getJsonEntity(
                "/user/repos?sort=updated&affiliation=owner,collaborator,organization_member&page=" + safePage + "&per_page=" + safePerPage,
                userAccessToken
            );
            hasNext = hasNextPage(entity.getHeaders());
            JsonNode arrayNode = entity.getBody();
            if (arrayNode != null && arrayNode.isArray()) {
                for (JsonNode repo : arrayNode) {
                    items.add(toRemoteRepoItem(repo, alreadyImportedFullNames));
                }
            }
        } else {
            ResponseEntity<JsonNode> entity = getJsonEntity(
                "/search/repositories?q=stars:>5000+language:Java&sort=stars&page=" + safePage + "&per_page=" + safePerPage,
                effectiveToken
            );
            hasNext = hasNextPage(entity.getHeaders());
            JsonNode itemsNode = entity.getBody() != null ? entity.getBody().path("items") : null;
            if (itemsNode != null && itemsNode.isArray()) {
                for (JsonNode repo : itemsNode) {
                    items.add(toRemoteRepoItem(repo, alreadyImportedFullNames));
                }
            }
        }

        GitHubSyncSnapshot.GitHubRateLimitInfo rl = getLastRateLimit(userAccessToken);
        return new GitHubRemoteRepoPageResponse(
            items,
            safePage,
            safePerPage,
            hasNext,
            rl != null ? new com.devpulse.dto.response.GitHubConnectionStatusResponse.GitHubRateLimitResponse(
                rl.limit(), rl.remaining(), rl.resetAt()
            ) : null
        );
    }

    public GitHubSyncSnapshot.GitHubRateLimitInfo getLastRateLimit() {
        return getLastRateLimit(null);
    }

    public GitHubSyncSnapshot.GitHubRateLimitInfo getLastRateLimit(String userAccessToken) {
        ScopeQuotaSnapshot snapshot = resolveQuotaSnapshot(scopeKey(resolveToken(userAccessToken)));
        return snapshot != null ? snapshot.info() : null;
    }

    public Optional<Instant> getActiveCooldown(String userAccessToken) {
        ScopeQuotaSnapshot snapshot = resolveQuotaSnapshot(scopeKey(resolveToken(userAccessToken)));
        if (snapshot == null) {
            return Optional.empty();
        }
        Instant now = Instant.now();
        if (snapshot.blockedUntil() != null && snapshot.blockedUntil().isAfter(now)) {
            return Optional.of(snapshot.blockedUntil());
        }
        GitHubSyncSnapshot.GitHubRateLimitInfo info = snapshot.info();
        if (info != null && info.remaining() <= 0 && info.resetAt() != null && info.resetAt().isAfter(now)) {
            return Optional.of(info.resetAt());
        }
        return Optional.empty();
    }

    public void assertQuotaAvailable(String userOrResolvedToken) {
        String resolved = resolveToken(userOrResolvedToken);
        String scope = scopeKey(resolved);
        ScopeQuotaSnapshot snapshot = resolveQuotaSnapshot(scope);
        if (snapshot == null) {
            return;
        }
        Instant now = Instant.now();
        if (snapshot.blockedUntil() != null && snapshot.blockedUntil().isAfter(now)) {
            String reason = StringUtils.hasText(snapshot.lastErrorReason())
                ? snapshot.lastErrorReason()
                : "GitHub API rate limit cooldown active. Next eligible retry at " + snapshot.blockedUntil();
            throw new GitHubRateLimitException(
                reason, snapshot.blockedUntil(), snapshot.info(), false, 429
            );
        }
        GitHubSyncSnapshot.GitHubRateLimitInfo info = snapshot.info();
        if (info != null && info.remaining() <= 0 && info.resetAt() != null && info.resetAt().isAfter(now)) {
            throw new GitHubRateLimitException(
                "GitHub API rate limit exceeded. Resets at " + info.resetAt(),
                info.resetAt(), info, false, 403
            );
        }
    }

    private List<String> fetchBranches(String fullName, String token, int maxPages) {
        List<String> names = new ArrayList<>();
        for (int page = 1; page <= maxPages; page++) {
            ResponseEntity<JsonNode> entity = getJsonEntity(
                "/repos/" + fullName + "/branches?per_page=" + PER_PAGE + "&page=" + page,
                token
            );
            JsonNode node = entity.getBody();
            if (node == null || !node.isArray() || node.isEmpty()) {
                break;
            }
            for (JsonNode branch : node) {
                String branchName = nullableText(branch.path("name"));
                if (StringUtils.hasText(branchName)) {
                    names.add(branchName);
                }
            }
            if (!hasNextPage(entity.getHeaders())) {
                break;
            }
        }
        return names;
    }

    private StageListResult<GitHubSyncSnapshot.GitHubCommitData> fetchCommitsPaginated(
            String fullName,
            String token,
            int maxPages,
            GitHubSyncCursor cursor
    ) {
        List<GitHubSyncSnapshot.GitHubCommitData> commits = new ArrayList<>();
        Instant maxCommitAt = cursor.commitSince();
        int detailFetches = 0;

        String sinceParam = cursor.commitSince() != null
            ? "&since=" + UriUtils.encodeQueryParam(cursor.commitSince().toString(), StandardCharsets.UTF_8)
            : "";

        for (int page = 1; page <= maxPages; page++) {
            ResponseEntity<JsonNode> entity = getJsonEntity(
                "/repos/" + fullName + "/commits?per_page=" + PER_PAGE + "&page=" + page + sinceParam,
                token
            );
            JsonNode node = entity.getBody();
            if (node == null || !node.isArray() || node.isEmpty()) {
                break;
            }
            boolean allKnownOnPage = true;
            for (JsonNode item : node) {
                String sha = item.path("sha").asText(null);
                if (sha == null) {
                    continue;
                }
                boolean alreadyKnownSha = cursor.knownCommitShas() != null && cursor.knownCommitShas().contains(sha);
                boolean alreadyEnrichedSha = cursor.knownEnrichedCommitShas() != null && cursor.knownEnrichedCommitShas().contains(sha);
                if (!alreadyKnownSha) {
                    allKnownOnPage = false;
                }

                JsonNode commitInfo = item.path("commit");
                JsonNode authorInfo = commitInfo.path("author");
                String committedAtStr = authorInfo.path("date").asText(null);
                Instant committedAt = committedAtStr != null ? Instant.parse(committedAtStr) : Instant.now();
                if (maxCommitAt == null || committedAt.isAfter(maxCommitAt)) {
                    maxCommitAt = committedAt;
                }

                int additions = item.path("stats").path("additions").asInt(0);
                int deletions = item.path("stats").path("deletions").asInt(0);
                int changedFiles = item.path("files").isArray() ? item.path("files").size() : 0;

                if (item.path("stats").isMissingNode()
                        && !alreadyEnrichedSha
                        && detailFetches < MAX_COMMIT_DETAIL_FETCHES
                        && hasHealthyRateLimit(token)) {
                    detailFetches++;
                    JsonNode detail = safeGetDetailJson("/repos/" + fullName + "/commits/" + sha, token);
                    if (detail != null) {
                        additions = detail.path("stats").path("additions").asInt(0);
                        deletions = detail.path("stats").path("deletions").asInt(0);
                        JsonNode filesNode = detail.path("files");
                        changedFiles = filesNode.isArray() ? filesNode.size() : 0;
                    }
                }

                commits.add(new GitHubSyncSnapshot.GitHubCommitData(
                    sha,
                    truncate(commitInfo.path("message").asText("No commit message"), 3900),
                    truncate(authorInfo.path("name").asText("Unknown"), 120),
                    authorInfo.path("email").asText(null),
                    nullableText(item.path("author").path("login")),
                    committedAt,
                    additions,
                    deletions,
                    changedFiles
                ));
            }
            if ((cursor.commitSince() != null && allKnownOnPage) || !hasNextPage(entity.getHeaders())) {
                break;
            }
        }
        return new StageListResult<>(commits, maxCommitAt);
    }

    private StageListResult<GitHubSyncSnapshot.GitHubPullRequestData> fetchPullRequestsPaginated(
            String fullName,
            String token,
            int maxPages,
            GitHubSyncCursor cursor
    ) {
        List<GitHubSyncSnapshot.GitHubPullRequestData> pullRequests = new ArrayList<>();
        Instant maxPrUpdatedAt = cursor.prUpdatedSince();
        int detailFetches = 0;

        for (int page = 1; page <= maxPages; page++) {
            ResponseEntity<JsonNode> entity = getJsonEntity(
                "/repos/" + fullName + "/pulls?state=all&sort=updated&direction=desc&per_page=" + PER_PAGE + "&page=" + page,
                token
            );
            JsonNode node = entity.getBody();
            if (node == null || !node.isArray() || node.isEmpty()) {
                break;
            }
            boolean reachedCursor = false;
            for (JsonNode pr : node) {
                int number = pr.path("number").asInt(0);
                if (number <= 0) {
                    continue;
                }
                Instant updatedAt = parseNullableInstant(pr.path("updated_at").asText(null));
                if (cursor.prUpdatedSince() != null && updatedAt != null && !updatedAt.isAfter(cursor.prUpdatedSince())) {
                    reachedCursor = true;
                    break;
                }
                if (updatedAt != null && (maxPrUpdatedAt == null || updatedAt.isAfter(maxPrUpdatedAt))) {
                    maxPrUpdatedAt = updatedAt;
                }

                String rawState = pr.path("state").asText("open");
                String mergedAtStr = pr.path("merged_at").asText(null);
                String closedAtStr = pr.path("closed_at").asText(null);
                boolean draft = pr.path("draft").asBoolean(false);

                PullRequestState state;
                if (StringUtils.hasText(mergedAtStr) && !"null".equals(mergedAtStr)) {
                    state = PullRequestState.MERGED;
                } else if ("closed".equalsIgnoreCase(rawState)) {
                    state = PullRequestState.CLOSED;
                } else if (draft) {
                    state = PullRequestState.DRAFT;
                } else {
                    state = PullRequestState.OPEN;
                }

                int additions = pr.path("additions").asInt(0);
                int deletions = pr.path("deletions").asInt(0);
                int reviewComments = pr.path("review_comments").asInt(0) + pr.path("comments").asInt(0);

                boolean skipEnrichedTerminal = (state == PullRequestState.MERGED || state == PullRequestState.CLOSED)
                    && cursor.knownTerminalEnrichedPrNumbers() != null
                    && cursor.knownTerminalEnrichedPrNumbers().contains(number);

                if (pr.path("additions").isMissingNode()
                        && !skipEnrichedTerminal
                        && detailFetches < MAX_PR_DETAIL_FETCHES
                        && hasHealthyRateLimit(token)) {
                    detailFetches++;
                    JsonNode detail = safeGetDetailJson("/repos/" + fullName + "/pulls/" + number, token);
                    if (detail != null) {
                        additions = detail.path("additions").asInt(0);
                        deletions = detail.path("deletions").asInt(0);
                        reviewComments = detail.path("review_comments").asInt(0) + detail.path("comments").asInt(0);
                    }
                }

                pullRequests.add(new GitHubSyncSnapshot.GitHubPullRequestData(
                    number,
                    truncate(pr.path("title").asText("Untitled PR"), 255),
                    truncate(nullableText(pr.path("body")), 3900),
                    state,
                    truncate(pr.path("head").path("ref").asText("feature"), 120),
                    truncate(pr.path("base").path("ref").asText("main"), 120),
                    nullableText(pr.path("user").path("login")),
                    parseNullableInstant(mergedAtStr),
                    parseNullableInstant(closedAtStr),
                    parseNullableInstant(pr.path("created_at").asText(null)),
                    additions,
                    deletions,
                    reviewComments,
                    updatedAt
                ));
            }
            if (reachedCursor || !hasNextPage(entity.getHeaders())) {
                break;
            }
        }
        return new StageListResult<>(pullRequests, maxPrUpdatedAt);
    }

    private StageListResult<GitHubSyncSnapshot.GitHubIssueData> fetchIssuesPaginated(
            String fullName,
            String token,
            int maxPages,
            GitHubSyncCursor cursor
    ) {
        List<GitHubSyncSnapshot.GitHubIssueData> issues = new ArrayList<>();
        Instant maxIssueUpdatedAt = cursor.issueUpdatedSince();
        String sinceParam = cursor.issueUpdatedSince() != null
            ? "&since=" + UriUtils.encodeQueryParam(cursor.issueUpdatedSince().toString(), StandardCharsets.UTF_8)
            : "";

        for (int page = 1; page <= maxPages; page++) {
            ResponseEntity<JsonNode> entity = getJsonEntity(
                "/repos/" + fullName + "/issues?state=all&sort=updated&direction=desc&per_page=" + PER_PAGE + "&page=" + page + sinceParam,
                token
            );
            JsonNode node = entity.getBody();
            if (node == null || !node.isArray() || node.isEmpty()) {
                break;
            }
            for (JsonNode item : node) {
                Instant updatedAt = parseNullableInstant(item.path("updated_at").asText(null));
                if (updatedAt != null && (maxIssueUpdatedAt == null || updatedAt.isAfter(maxIssueUpdatedAt))) {
                    maxIssueUpdatedAt = updatedAt;
                }
                // GitHub /issues endpoint also returns PRs with a "pull_request" object; skip PRs here
                if (!item.path("pull_request").isMissingNode() && !item.path("pull_request").isNull()) {
                    continue;
                }
                int number = item.path("number").asInt(0);
                if (number <= 0) {
                    continue;
                }
                String rawState = item.path("state").asText("open");
                IssueStatus status = "closed".equalsIgnoreCase(rawState) ? IssueStatus.CLOSED : IssueStatus.OPEN;

                List<String> labels = new ArrayList<>();
                JsonNode labelsNode = item.path("labels");
                if (labelsNode.isArray()) {
                    for (JsonNode label : labelsNode) {
                        String labelName = nullableText(label.path("name"));
                        if (labelName != null) {
                            labels.add(labelName.toLowerCase(Locale.ROOT));
                        }
                    }
                }

                issues.add(new GitHubSyncSnapshot.GitHubIssueData(
                    number,
                    truncate(item.path("title").asText("GitHub Issue #" + number), 255),
                    truncate(nullableText(item.path("body")), 3900),
                    status,
                    nullableText(item.path("html_url")),
                    nullableText(item.path("user").path("login")),
                    nullableText(item.path("assignee").path("login")),
                    labels,
                    parseNullableInstant(item.path("closed_at").asText(null))
                ));
            }
            if (!hasNextPage(entity.getHeaders())) {
                break;
            }
        }
        return new StageListResult<>(issues, maxIssueUpdatedAt);
    }

    private boolean hasHealthyRateLimit(String token) {
        ScopeQuotaSnapshot snapshot = resolveQuotaSnapshot(scopeKey(token));
        if (snapshot == null) {
            return true;
        }
        Instant now = Instant.now();
        if (snapshot.blockedUntil() != null && snapshot.blockedUntil().isAfter(now)) {
            return false;
        }
        GitHubSyncSnapshot.GitHubRateLimitInfo info = snapshot.info();
        int reserve = Math.max(0, appProperties.getGithub().getMinRateLimitReserve());
        return info == null || info.remaining() > reserve;
    }

    private JsonNode safeGetDetailJson(String uri, String token) {
        try {
            return getJson(uri, token);
        } catch (GitHubRateLimitException | GitHubUnauthorizedException ex) {
            // Never swallow quota exhaustion or invalid token errors; abort further calls immediately
            throw ex;
        } catch (ExternalIntegrationException | RestClientException ex) {
            log.debug("Skipping optional GitHub detail enrichment for {}: {}", uri, ex.getMessage());
            return null;
        }
    }

    private GitHubRemoteRepoPageResponse.GitHubRemoteRepoItem toRemoteRepoItem(JsonNode repo, Set<String> imported) {
        String fullName = repo.path("full_name").asText();
        return new GitHubRemoteRepoPageResponse.GitHubRemoteRepoItem(
            repo.path("id").asLong(),
            repo.path("name").asText(),
            fullName,
            repo.path("owner").path("login").asText(),
            repo.path("html_url").asText(),
            repo.path("default_branch").asText("main"),
            nullableText(repo.path("language")),
            truncate(nullableText(repo.path("description")), 500),
            repo.path("private").asBoolean(false),
            repo.path("stargazers_count").asInt(0),
            repo.path("forks_count").asInt(0),
            repo.path("open_issues_count").asInt(0),
            imported.contains(fullName.toLowerCase(Locale.ROOT))
        );
    }

    private JsonNode getJson(String uri, String token) {
        return getJsonEntity(uri, token).getBody();
    }

    private ResponseEntity<JsonNode> getJsonEntity(String uri, String token) {
        String scope = scopeKey(token);
        int maxRetries = Math.max(0, appProperties.getGithub().getMaxTransientRetries());
        int attempt = 0;

        while (true) {
            try {
                RestClient.RequestHeadersSpec<?> request = apiRestClient.get().uri(uri);
                if (StringUtils.hasText(token)) {
                    request = request.header(HttpHeaders.AUTHORIZATION, "Bearer " + token);
                }
                ResponseEntity<JsonNode> response = request.retrieve().toEntity(JsonNode.class);
                recordSuccessHeaders(response.getHeaders(), scope);
                return response;
            } catch (HttpClientErrorException ex) {
                HttpStatusCode status = ex.getStatusCode();
                HttpHeaders headers = ex.getResponseHeaders();
                GitHubSyncSnapshot.GitHubRateLimitInfo capturedInfo = parseRateLimitHeaders(headers);

                if (status.value() == 401) {
                    throw new GitHubUnauthorizedException(
                        "GitHub token is invalid or expired. Please reconnect GitHub OAuth.", ex
                    );
                }
                if (status.value() == 403 || status.value() == 429) {
                    throw handleRateLimitOrForbidden(status.value(), headers, ex.getResponseBodyAsString(), capturedInfo, scope, ex);
                }
                if (capturedInfo != null) {
                    persistScopeState(scope, capturedInfo, null, null);
                }
                if (status.value() == 404) {
                    throw new ExternalIntegrationException("GitHub resource not found for path: " + uri, ex);
                }
                throw new ExternalIntegrationException("GitHub API returned HTTP " + status.value() + ": " + ex.getStatusText(), ex);
            } catch (HttpServerErrorException | ResourceAccessException ex) {
                if (attempt < maxRetries) {
                    attempt++;
                    sleepBackoffWithJitter(attempt);
                    continue;
                }
                throw translateTransportException("Failed to reach GitHub API", ex);
            } catch (RestClientException ex) {
                throw translateTransportException("Failed to reach GitHub API", ex);
            }
        }
    }

    private ExternalIntegrationException handleRateLimitOrForbidden(
            int statusCode,
            HttpHeaders headers,
            String body,
            GitHubSyncSnapshot.GitHubRateLimitInfo headerInfo,
            String scope,
            HttpClientErrorException ex
    ) {
        String bodyLower = body != null ? body.toLowerCase(Locale.ROOT) : "";
        String remainingHeader = headers != null ? headers.getFirst("X-RateLimit-Remaining") : null;
        Instant retryAfterAt = parseRetryAfter(headers);

        boolean primaryLimit = (statusCode == 403 && "0".equals(remainingHeader))
            || (statusCode == 403 && bodyLower.contains("api rate limit exceeded") && !bodyLower.contains("secondary"));
        boolean secondaryLimit = statusCode == 403 && !primaryLimit
            && (retryAfterAt != null
                || bodyLower.contains("secondary rate limit")
                || bodyLower.contains("abuse detection")
                || bodyLower.contains("wait a few minutes"));
        boolean tooManyRequests = statusCode == 429;

        if (primaryLimit || secondaryLimit || tooManyRequests) {
            Instant resetAt = headerInfo != null ? headerInfo.resetAt() : null;
            Instant defaultCooldown = Instant.now().plusSeconds(
                Math.max(10, appProperties.getGithub().getSecondaryRateLimitCooldownSeconds())
            );
            Instant effectiveRetryAt;
            if (primaryLimit) {
                effectiveRetryAt = resetAt != null ? resetAt : (retryAfterAt != null ? retryAfterAt : defaultCooldown);
            } else {
                effectiveRetryAt = retryAfterAt != null ? retryAfterAt : defaultCooldown;
            }

            String message;
            if (secondaryLimit) {
                message = "GitHub secondary rate limit triggered. Retry after " + effectiveRetryAt;
            } else if (tooManyRequests) {
                message = "GitHub API returned HTTP 429 rate limit exceeded. Retry after " + effectiveRetryAt;
            } else {
                message = "GitHub API rate limit exceeded."
                    + (resetAt != null ? " Resets at " + resetAt : " Retry after " + effectiveRetryAt);
            }

            GitHubSyncSnapshot.GitHubRateLimitInfo effectiveInfo = headerInfo;
            if (effectiveInfo == null && primaryLimit) {
                effectiveInfo = new GitHubSyncSnapshot.GitHubRateLimitInfo(0, 0, effectiveRetryAt);
            }
            persistScopeState(scope, effectiveInfo, effectiveRetryAt, message);
            return new GitHubRateLimitException(message, effectiveRetryAt, effectiveInfo, secondaryLimit, statusCode, ex);
        }

        if (headerInfo != null) {
            persistScopeState(scope, headerInfo, null, null);
        }
        return new ExternalIntegrationException(
            "GitHub API denied access (HTTP 403). Verify repository visibility and OAuth permissions.", ex
        );
    }

    private void sleepBackoffWithJitter(int attempt) {
        long baseMs = appProperties.getGithub().getInitialBackoffMs();
        if (baseMs <= 0) {
            return;
        }
        long exponential = baseMs * (1L << Math.max(0, attempt - 1));
        long jitter = ThreadLocalRandom.current().nextLong(0L, Math.max(1L, baseMs / 2 + 1));
        long sleepMs = Math.min(exponential + jitter, 5000L);
        try {
            Thread.sleep(sleepMs);
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
        }
    }

    private ExternalIntegrationException translateTransportException(String context, RestClientException ex) {
        Throwable root = ex;
        while (root.getCause() != null) {
            root = root.getCause();
        }
        log.warn("{}: {} ({})", context, root.getClass().getSimpleName(), isTimeoutException(ex) ? "timeout" : "transport");
        if (isTimeoutException(ex)) {
            return new ExternalIntegrationException(context + ": request timed out while waiting for GitHub.", ex);
        }
        if (hasSslCause(ex)) {
            return new ExternalIntegrationException(
                context + ": GitHub TLS certificate validation failed. Check Java truststore or HTTPS proxy.", ex
            );
        }
        if (ex instanceof ResourceAccessException) {
            return new ExternalIntegrationException(context + ": unable to connect to GitHub.", ex);
        }
        return new ExternalIntegrationException(context + ".", ex);
    }

    private boolean hasSslCause(Throwable ex) {
        Throwable cursor = ex;
        while (cursor != null) {
            if (cursor instanceof SSLException) {
                return true;
            }
            cursor = cursor.getCause();
        }
        return false;
    }

    private boolean isTimeoutException(Throwable ex) {
        Throwable cursor = ex;
        while (cursor != null) {
            if (cursor instanceof SocketTimeoutException || cursor instanceof HttpTimeoutException) {
                return true;
            }
            String message = cursor.getMessage();
            if (message != null && message.toLowerCase(Locale.ROOT).contains("timed out")) {
                return true;
            }
            cursor = cursor.getCause();
        }
        return false;
    }

    private void recordSuccessHeaders(HttpHeaders headers, String scope) {
        GitHubSyncSnapshot.GitHubRateLimitInfo info = parseRateLimitHeaders(headers);
        if (info == null) {
            return;
        }
        Instant blockedUntil = (info.remaining() <= 0 && info.resetAt() != null && info.resetAt().isAfter(Instant.now()))
            ? info.resetAt()
            : null;
        persistScopeState(scope, info, blockedUntil, null);
    }

    private GitHubSyncSnapshot.GitHubRateLimitInfo parseRateLimitHeaders(HttpHeaders headers) {
        if (headers == null) {
            return null;
        }
        String limitStr = headers.getFirst("X-RateLimit-Limit");
        String remainingStr = headers.getFirst("X-RateLimit-Remaining");
        String resetStr = headers.getFirst("X-RateLimit-Reset");
        if (limitStr != null && remainingStr != null) {
            try {
                int limit = Integer.parseInt(limitStr.trim());
                int remaining = Integer.parseInt(remainingStr.trim());
                Instant resetAt = StringUtils.hasText(resetStr)
                    ? Instant.ofEpochSecond(Long.parseLong(resetStr.trim()))
                    : null;
                return new GitHubSyncSnapshot.GitHubRateLimitInfo(limit, remaining, resetAt);
            } catch (NumberFormatException ignored) {
                return null;
            }
        }
        return null;
    }

    private Instant parseRetryAfter(HttpHeaders headers) {
        if (headers == null) {
            return null;
        }
        String raw = headers.getFirst(HttpHeaders.RETRY_AFTER);
        if (!StringUtils.hasText(raw)) {
            return null;
        }
        String trimmed = raw.trim();
        try {
            long delaySeconds = Long.parseLong(trimmed);
            return Instant.now().plusSeconds(Math.max(1L, delaySeconds));
        } catch (NumberFormatException ignored) {
            try {
                return ZonedDateTime.parse(trimmed, DateTimeFormatter.RFC_1123_DATE_TIME).toInstant();
            } catch (DateTimeParseException ignoredDate) {
                return null;
            }
        }
    }

    private void persistScopeState(
            String scope,
            GitHubSyncSnapshot.GitHubRateLimitInfo info,
            Instant blockedUntil,
            String errorReason
    ) {
        ScopeQuotaSnapshot existing = quotaByScope.get(scope);
        GitHubSyncSnapshot.GitHubRateLimitInfo mergedInfo = info != null
            ? info
            : (existing != null ? existing.info() : null);
        ScopeQuotaSnapshot updated = new ScopeQuotaSnapshot(mergedInfo, blockedUntil, truncate(errorReason, 380));
        quotaByScope.put(scope, updated);

        if (rateLimitStateRepository == null) {
            return;
        }
        try {
            Runnable saveAction = () -> {
                GitHubRateLimitState state = rateLimitStateRepository.findByScopeKey(scope)
                    .orElseGet(() -> {
                        GitHubRateLimitState s = new GitHubRateLimitState();
                        s.setScopeKey(scope);
                        return s;
                    });
                if (mergedInfo != null) {
                    state.setRateLimitLimit(mergedInfo.limit());
                    state.setRateLimitRemaining(mergedInfo.remaining());
                    state.setRateLimitResetAt(mergedInfo.resetAt());
                }
                state.setBlockedUntil(blockedUntil);
                state.setLastErrorReason(truncate(errorReason, 380));
                rateLimitStateRepository.save(state);
            };
            if (requiresNewTx != null) {
                requiresNewTx.executeWithoutResult(status -> saveAction.run());
            } else {
                saveAction.run();
            }
        } catch (DataIntegrityViolationException ex) {
            log.debug("Concurrent write on GitHub rate limit state for scope {}", scope);
        } catch (RuntimeException ex) {
            log.debug("Unable to persist GitHub rate limit state for scope {}: {}", scope, ex.getMessage());
        }
    }

    private ScopeQuotaSnapshot resolveQuotaSnapshot(String scope) {
        ScopeQuotaSnapshot cached = quotaByScope.get(scope);
        if (rateLimitStateRepository == null) {
            return cached;
        }
        try {
            Optional<GitHubRateLimitState> persistedOpt = rateLimitStateRepository.findByScopeKey(scope);
            if (persistedOpt.isPresent()) {
                GitHubRateLimitState state = persistedOpt.get();
                GitHubSyncSnapshot.GitHubRateLimitInfo info = (state.getRateLimitLimit() != null && state.getRateLimitRemaining() != null)
                    ? new GitHubSyncSnapshot.GitHubRateLimitInfo(
                        state.getRateLimitLimit(), state.getRateLimitRemaining(), state.getRateLimitResetAt()
                    )
                    : null;
                ScopeQuotaSnapshot persistedSnapshot = new ScopeQuotaSnapshot(
                    info, state.getBlockedUntil(), state.getLastErrorReason()
                );
                quotaByScope.put(scope, persistedSnapshot);
                return persistedSnapshot;
            }
        } catch (RuntimeException ex) {
            log.debug("Unable to load persisted GitHub rate limit state: {}", ex.getMessage());
        }
        return cached;
    }

    private void reportProgress(Consumer<String> progressCallback, String stage) {
        if (progressCallback != null) {
            try {
                progressCallback.accept(stage);
            } catch (RuntimeException ignored) {
            }
        }
    }

    private String scopeKey(String token) {
        if (!StringUtils.hasText(token)) {
            return ANONYMOUS_SCOPE;
        }
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(token.getBytes(StandardCharsets.UTF_8));
            return "token:" + HexFormat.of().formatHex(hash);
        } catch (Exception ex) {
            return "token:" + Integer.toHexString(token.hashCode());
        }
    }

    private boolean hasNextPage(HttpHeaders headers) {
        String linkHeader = headers.getFirst("Link");
        return StringUtils.hasText(linkHeader) && linkHeader.contains("rel=\"next\"");
    }

    private String resolveToken(String userAccessToken) {
        if (StringUtils.hasText(userAccessToken)) {
            return userAccessToken;
        }
        return appProperties.getGithub().getToken();
    }

    private String nullableText(JsonNode node) {
        if (node == null || node.isNull() || node.isMissingNode()) {
            return null;
        }
        String text = node.asText();
        return "null".equals(text) ? null : text;
    }

    private Instant parseNullableInstant(String raw) {
        if (!StringUtils.hasText(raw) || "null".equals(raw)) {
            return null;
        }
        return Instant.parse(raw);
    }

    private String truncate(String value, int maxLength) {
        if (value == null || value.length() <= maxLength) {
            return value;
        }
        return value.substring(0, maxLength);
    }

    private record ScopeQuotaSnapshot(
        GitHubSyncSnapshot.GitHubRateLimitInfo info,
        Instant blockedUntil,
        String lastErrorReason
    ) {
    }

    private record StageListResult<T>(
        List<T> items,
        Instant maxCursorAt
    ) {
    }

    public record OAuthTokenExchangeResult(String accessToken, String scope) {
    }

    public record GitHubUserProfile(Long id, String login, String avatarUrl) {
    }

    public record PullRequestDiffPayload(
        int prNumber,
        String title,
        String description,
        String sourceBranch,
        String targetBranch,
        List<PullRequestDiffFile> files
    ) {
    }

    public record PullRequestDiffFile(
        String filename,
        String status,
        int additions,
        int deletions,
        String patch
    ) {
    }
}
