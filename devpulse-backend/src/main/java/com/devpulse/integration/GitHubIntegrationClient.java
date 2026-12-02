package com.devpulse.integration;

import com.devpulse.config.AppProperties;
import com.devpulse.dto.response.GitHubRemoteRepoPageResponse;
import com.devpulse.entity.enums.IssueStatus;
import com.devpulse.entity.enums.PullRequestState;
import com.devpulse.exception.BadRequestException;
import com.devpulse.exception.ExternalIntegrationException;
import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.util.UriUtils;

import java.net.SocketTimeoutException;
import java.net.http.HttpTimeoutException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

@Component
public class GitHubIntegrationClient {

    private static final String ANONYMOUS_SCOPE = "anon";

    private final RestClient apiRestClient;
    private final RestClient oauthRestClient;
    private final AppProperties appProperties;
    private final Map<String, GitHubSyncSnapshot.GitHubRateLimitInfo> rateLimitsByScope = new ConcurrentHashMap<>();

    public GitHubIntegrationClient(RestClient.Builder restClientBuilder, AppProperties appProperties) {
        this.appProperties = appProperties;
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
        String effectiveToken = resolveToken(userAccessToken);
        try {
            JsonNode repoNode = getJson("/repos/" + fullName, effectiveToken);
            if (repoNode == null || repoNode.isNull()) {
                throw new ExternalIntegrationException("GitHub repository not found: " + fullName);
            }

            int maxPages = Math.max(1, appProperties.getGithub().getMaxSyncPages());
            List<GitHubSyncSnapshot.GitHubCommitData> commits = fetchCommitsPaginated(fullName, effectiveToken, maxPages);
            List<GitHubSyncSnapshot.GitHubPullRequestData> pullRequests = fetchPullRequestsPaginated(fullName, effectiveToken, maxPages);
            List<GitHubSyncSnapshot.GitHubIssueData> issues = fetchIssuesPaginated(fullName, effectiveToken, maxPages);

            return new GitHubSyncSnapshot(
                nullableText(repoNode.path("owner").path("login")),
                repoNode.path("default_branch").asText("main"),
                nullableText(repoNode.path("language")),
                truncate(nullableText(repoNode.path("description")), 500),
                repoNode.path("private").asBoolean(false),
                repoNode.path("stargazers_count").asInt(0),
                repoNode.path("forks_count").asInt(0),
                repoNode.path("open_issues_count").asInt(0),
                commits,
                pullRequests,
                issues,
                getLastRateLimit(userAccessToken)
            );
        } catch (ExternalIntegrationException ex) {
            throw ex;
        } catch (RestClientException ex) {
            throw translateTransportException("Failed to sync repository from GitHub API", ex);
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
        String effectiveToken = resolveToken(userAccessToken);
        return rateLimitsByScope.get(scopeKey(effectiveToken));
    }

    private List<GitHubSyncSnapshot.GitHubCommitData> fetchCommitsPaginated(String fullName, String token, int maxPages) {
        List<GitHubSyncSnapshot.GitHubCommitData> commits = new ArrayList<>();
        for (int page = 1; page <= maxPages; page++) {
            ResponseEntity<JsonNode> entity = getJsonEntity("/repos/" + fullName + "/commits?per_page=30&page=" + page, token);
            JsonNode node = entity.getBody();
            if (node == null || !node.isArray() || node.isEmpty()) {
                break;
            }
            for (JsonNode item : node) {
                String sha = item.path("sha").asText(null);
                if (sha == null) {
                    continue;
                }
                JsonNode commitInfo = item.path("commit");
                JsonNode authorInfo = commitInfo.path("author");
                String committedAtStr = authorInfo.path("date").asText(null);
                Instant committedAt = committedAtStr != null ? Instant.parse(committedAtStr) : Instant.now();

                commits.add(new GitHubSyncSnapshot.GitHubCommitData(
                    sha,
                    truncate(commitInfo.path("message").asText("No commit message"), 3900),
                    truncate(authorInfo.path("name").asText("Unknown"), 120),
                    authorInfo.path("email").asText(null),
                    nullableText(item.path("author").path("login")),
                    committedAt
                ));
            }
            if (!hasNextPage(entity.getHeaders())) {
                break;
            }
        }
        return commits;
    }

    private List<GitHubSyncSnapshot.GitHubPullRequestData> fetchPullRequestsPaginated(String fullName, String token, int maxPages) {
        List<GitHubSyncSnapshot.GitHubPullRequestData> pullRequests = new ArrayList<>();
        for (int page = 1; page <= maxPages; page++) {
            ResponseEntity<JsonNode> entity = getJsonEntity("/repos/" + fullName + "/pulls?state=all&per_page=30&page=" + page, token);
            JsonNode node = entity.getBody();
            if (node == null || !node.isArray() || node.isEmpty()) {
                break;
            }
            for (JsonNode pr : node) {
                int number = pr.path("number").asInt(0);
                if (number <= 0) {
                    continue;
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

                pullRequests.add(new GitHubSyncSnapshot.GitHubPullRequestData(
                    number,
                    truncate(pr.path("title").asText("Untitled PR"), 255),
                    truncate(nullableText(pr.path("body")), 3900),
                    state,
                    truncate(pr.path("head").path("ref").asText("feature"), 120),
                    truncate(pr.path("base").path("ref").asText("main"), 120),
                    nullableText(pr.path("user").path("login")),
                    parseNullableInstant(mergedAtStr),
                    parseNullableInstant(closedAtStr)
                ));
            }
            if (!hasNextPage(entity.getHeaders())) {
                break;
            }
        }
        return pullRequests;
    }

    private List<GitHubSyncSnapshot.GitHubIssueData> fetchIssuesPaginated(String fullName, String token, int maxPages) {
        List<GitHubSyncSnapshot.GitHubIssueData> issues = new ArrayList<>();
        for (int page = 1; page <= maxPages; page++) {
            ResponseEntity<JsonNode> entity = getJsonEntity("/repos/" + fullName + "/issues?state=all&per_page=30&page=" + page, token);
            JsonNode node = entity.getBody();
            if (node == null || !node.isArray() || node.isEmpty()) {
                break;
            }
            for (JsonNode item : node) {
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
                            labels.add(labelName.toLowerCase());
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
        return issues;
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
            imported.contains(fullName.toLowerCase())
        );
    }

    private JsonNode getJson(String uri, String token) {
        return getJsonEntity(uri, token).getBody();
    }

    private ResponseEntity<JsonNode> getJsonEntity(String uri, String token) {
        String scope = scopeKey(token);
        try {
            RestClient.RequestHeadersSpec<?> request = apiRestClient.get().uri(uri);
            if (StringUtils.hasText(token)) {
                request = request.header(HttpHeaders.AUTHORIZATION, "Bearer " + token);
            }
            ResponseEntity<JsonNode> response = request.retrieve().toEntity(JsonNode.class);
            captureRateLimit(response.getHeaders(), scope);
            return response;
        } catch (HttpClientErrorException ex) {
            captureRateLimit(ex.getResponseHeaders(), scope);
            HttpStatusCode status = ex.getStatusCode();
            if (status.value() == 403 || status.value() == 429) {
                String remaining = ex.getResponseHeaders() != null ? ex.getResponseHeaders().getFirst("X-RateLimit-Remaining") : null;
                if ("0".equals(remaining) || status.value() == 429) {
                    GitHubSyncSnapshot.GitHubRateLimitInfo rl = rateLimitsByScope.get(scope);
                    String resetInfo = rl != null && rl.resetAt() != null ? " Resets at " + rl.resetAt() : "";
                    throw new ExternalIntegrationException("GitHub API rate limit exceeded." + resetInfo, ex);
                }
            }
            if (status.value() == 404) {
                throw new ExternalIntegrationException("GitHub resource not found for path: " + uri, ex);
            }
            if (status.value() == 401) {
                throw new ExternalIntegrationException("GitHub token is invalid or expired. Please reconnect GitHub OAuth.", ex);
            }
            throw new ExternalIntegrationException("GitHub API returned HTTP " + status.value() + ": " + ex.getStatusText(), ex);
        } catch (RestClientException ex) {
            throw translateTransportException("Failed to reach GitHub API", ex);
        }
    }

    private ExternalIntegrationException translateTransportException(String context, RestClientException ex) {
        if (isTimeoutException(ex)) {
            return new ExternalIntegrationException(context + ": request timed out while waiting for GitHub.", ex);
        }
        if (ex instanceof ResourceAccessException) {
            return new ExternalIntegrationException(context + ": unable to connect to GitHub.", ex);
        }
        return new ExternalIntegrationException(context + ".", ex);
    }

    private boolean isTimeoutException(Throwable ex) {
        Throwable cursor = ex;
        while (cursor != null) {
            if (cursor instanceof SocketTimeoutException || cursor instanceof HttpTimeoutException) {
                return true;
            }
            String message = cursor.getMessage();
            if (message != null && message.toLowerCase().contains("timed out")) {
                return true;
            }
            cursor = cursor.getCause();
        }
        return false;
    }

    private void captureRateLimit(HttpHeaders headers, String scope) {
        if (headers == null) {
            return;
        }
        String limitStr = headers.getFirst("X-RateLimit-Limit");
        String remainingStr = headers.getFirst("X-RateLimit-Remaining");
        String resetStr = headers.getFirst("X-RateLimit-Reset");
        if (limitStr != null && remainingStr != null) {
            try {
                int limit = Integer.parseInt(limitStr);
                int remaining = Integer.parseInt(remainingStr);
                Instant resetAt = resetStr != null ? Instant.ofEpochSecond(Long.parseLong(resetStr)) : null;
                rateLimitsByScope.put(scope, new GitHubSyncSnapshot.GitHubRateLimitInfo(limit, remaining, resetAt));
            } catch (NumberFormatException ignored) {
                // Ignore malformed rate-limit header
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

    private String truncate(String value, int maxLen) {
        if (value == null || value.length() <= maxLen) {
            return value;
        }
        return value.substring(0, maxLen);
    }

    public record OAuthTokenExchangeResult(String accessToken, String scope) {}

    public record GitHubUserProfile(long id, String login, String avatarUrl) {}
}
