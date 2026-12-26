package com.devpulse.integration;

import com.devpulse.config.AppProperties;
import com.devpulse.config.RestClientConfig;
import com.devpulse.dto.response.GitHubRemoteRepoPageResponse;
import com.devpulse.entity.enums.IssueStatus;
import com.devpulse.entity.enums.PullRequestState;
import com.devpulse.exception.BadRequestException;
import com.devpulse.exception.ExternalIntegrationException;
import com.devpulse.exception.GitHubPartialSyncException;
import com.devpulse.exception.GitHubRateLimitException;
import com.devpulse.repository.GitHubRateLimitStateRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.client.ClientHttpRequestFactory;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.net.SocketTimeoutException;
import java.time.Instant;
import java.util.Map;
import java.util.Set;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.*;
import static org.springframework.test.web.client.response.MockRestResponseCreators.*;

class GitHubIntegrationClientTest {

    private AppProperties props;
    private RestClient.Builder builder;
    private MockRestServiceServer server;
    private GitHubIntegrationClient client;

    @BeforeEach
    void setUp() {
        props = new AppProperties();
        props.getGithub().setApiBaseUrl("https://api.github.test");
        props.getGithub().setOauthBaseUrl("https://github.test");
        props.getGithub().setClientId("client-id-123");
        props.getGithub().setClientSecret("client-secret-456");
        props.getGithub().setRedirectUri("http://localhost:5173/settings?github_oauth=callback");
        props.getGithub().setMaxSyncPages(2);
        props.getGithub().setInitialBackoffMs(0L);
        props.getGithub().setMaxTransientRetries(1);

        builder = RestClient.builder();
        server = MockRestServiceServer.bindTo(builder).build();
        client = new GitHubIntegrationClient(builder, props);
    }

    @Test
    void exchangeCodeForToken_ShouldParseTokenAndRejectMissingConfig() {
        server.expect(requestTo("https://github.test/login/oauth/access_token"))
            .andExpect(method(HttpMethod.POST))
            .andRespond(withSuccess("{\"access_token\":\"gho_test_abc\",\"scope\":\"repo read:user\"}", MediaType.APPLICATION_JSON));

        GitHubIntegrationClient.OAuthTokenExchangeResult res = client.exchangeCodeForToken("oauth-code-1");
        assertEquals("gho_test_abc", res.accessToken());
        assertEquals("repo read:user", res.scope());
        server.verify();

        AppProperties unconfiguredProps = new AppProperties();
        GitHubIntegrationClient unconfiguredClient = new GitHubIntegrationClient(RestClient.builder(), unconfiguredProps);
        assertThrows(BadRequestException.class, () -> unconfiguredClient.exchangeCodeForToken("oauth-code-1"));
    }

    @Test
    void fetchRemoteRepositories_ShouldPaginateMarkImportedAndIsolateRateLimits() {
        HttpHeaders headersA = new HttpHeaders();
        headersA.add("Link", "<https://api.github.test/user/repos?page=2>; rel=\"next\"");
        headersA.add("X-RateLimit-Limit", "5000");
        headersA.add("X-RateLimit-Remaining", "4910");
        headersA.add("X-RateLimit-Reset", "1796200000");

        server.expect(requestTo(containsString("/user/repos")))
            .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer token-user-a"))
            .andRespond(withSuccess("""
                [
                  {
                    "id": 101,
                    "name": "devpulse",
                    "full_name": "org/devpulse",
                    "owner": {"login": "org"},
                    "html_url": "https://github.com/org/devpulse",
                    "default_branch": "main",
                    "language": "Java",
                    "description": "Engineering intelligence",
                    "private": false,
                    "stargazers_count": 120,
                    "forks_count": 15,
                    "open_issues_count": 4
                  }
                ]
                """, MediaType.APPLICATION_JSON).headers(headersA));

        HttpHeaders headersB = new HttpHeaders();
        headersB.add("X-RateLimit-Limit", "5000");
        headersB.add("X-RateLimit-Remaining", "12");
        headersB.add("X-RateLimit-Reset", "1796200500");

        server.expect(requestTo(containsString("/user/repos")))
            .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer token-user-b"))
            .andRespond(withSuccess("[]", MediaType.APPLICATION_JSON).headers(headersB));

        GitHubRemoteRepoPageResponse pageA = client.fetchRemoteRepositories(
            "token-user-a", null, 1, 20, Set.of("org/devpulse")
        );
        GitHubRemoteRepoPageResponse pageB = client.fetchRemoteRepositories(
            "token-user-b", null, 1, 20, Set.of()
        );

        assertTrue(pageA.hasNextPage());
        assertEquals(1, pageA.items().size());
        assertTrue(pageA.items().get(0).alreadyImported());
        assertEquals(4910, client.getLastRateLimit("token-user-a").remaining());
        assertEquals(12, client.getLastRateLimit("token-user-b").remaining());
        assertNull(client.getLastRateLimit());
        assertFalse(pageB.hasNextPage());
        server.verify();
    }

    @Test
    void fetchRepositorySnapshot_ShouldParsePaginatedCommitsPrsAndFilterPrsFromIssues() {
        HttpHeaders page1Link = new HttpHeaders();
        page1Link.add("Link", "<https://api.github.test/repos/org/api/commits?page=2>; rel=\"next\"");
        HttpHeaders lastHeaders = new HttpHeaders();
        lastHeaders.add("X-RateLimit-Limit", "5000");
        lastHeaders.add("X-RateLimit-Remaining", "4995");
        lastHeaders.add("X-RateLimit-Reset", "1796200000");

        server.expect(requestTo("https://api.github.test/repos/org/api"))
            .andRespond(withSuccess("""
                {"owner":{"login":"org"},"default_branch":"main","language":"Java","description":"API","private":false,"stargazers_count":9,"forks_count":2,"open_issues_count":1}
                """, MediaType.APPLICATION_JSON).headers(lastHeaders));

        server.expect(requestTo("https://api.github.test/repos/org/api/branches?per_page=100&page=1"))
            .andRespond(withSuccess("""
                [{"name":"main"},{"name":"develop"}]
                """, MediaType.APPLICATION_JSON).headers(lastHeaders));

        server.expect(requestTo("https://api.github.test/repos/org/api/commits?per_page=100&page=1"))
            .andRespond(withSuccess("""
                [{"sha":"sha1","commit":{"message":"init","author":{"name":"Alice","email":"a@dev.io","date":"2026-11-01T10:00:00Z"}},"author":{"login":"alice"}}]
                """, MediaType.APPLICATION_JSON).headers(page1Link));

        server.expect(requestTo("https://api.github.test/repos/org/api/commits/sha1"))
            .andRespond(withSuccess("""
                {"sha":"sha1","stats":{"additions":120,"deletions":30},"files":[{"filename":"A.java"},{"filename":"B.java"}]}
                """, MediaType.APPLICATION_JSON).headers(lastHeaders));

        server.expect(requestTo("https://api.github.test/repos/org/api/commits?per_page=100&page=2"))
            .andRespond(withSuccess("""
                [{"sha":"sha2","commit":{"message":"feat","author":{"name":"Bob","email":"b@dev.io","date":"2026-11-02T10:00:00Z"}},"author":{"login":"bob"}}]
                """, MediaType.APPLICATION_JSON).headers(lastHeaders));

        server.expect(requestTo("https://api.github.test/repos/org/api/commits/sha2"))
            .andRespond(withSuccess("""
                {"sha":"sha2","stats":{"additions":45,"deletions":10},"files":[{"filename":"C.java"}]}
                """, MediaType.APPLICATION_JSON).headers(lastHeaders));

        server.expect(requestTo("https://api.github.test/repos/org/api/pulls?state=all&sort=updated&direction=desc&per_page=100&page=1"))
            .andRespond(withSuccess("""
                [
                  {"number":10,"title":"Merged PR","body":"body","state":"closed","created_at":"2026-11-01T08:00:00Z","updated_at":"2026-11-03T10:00:00Z","merged_at":"2026-11-03T10:00:00Z","closed_at":"2026-11-03T10:00:00Z","draft":false,"head":{"ref":"feat"},"base":{"ref":"main"},"user":{"login":"alice"}},
                  {"number":11,"title":"Draft PR","body":null,"state":"open","created_at":"2026-11-02T09:00:00Z","updated_at":"2026-11-04T09:00:00Z","merged_at":null,"closed_at":null,"draft":true,"head":{"ref":"wip"},"base":{"ref":"main"},"user":{"login":"bob"}}
                ]
                """, MediaType.APPLICATION_JSON).headers(lastHeaders));

        server.expect(requestTo("https://api.github.test/repos/org/api/pulls/10"))
            .andRespond(withSuccess("""
                {"number":10,"additions":220,"deletions":40,"review_comments":5,"comments":2}
                """, MediaType.APPLICATION_JSON).headers(lastHeaders));

        server.expect(requestTo("https://api.github.test/repos/org/api/pulls/11"))
            .andRespond(withSuccess("""
                {"number":11,"additions":18,"deletions":4,"review_comments":1,"comments":0}
                """, MediaType.APPLICATION_JSON).headers(lastHeaders));

        server.expect(requestTo("https://api.github.test/repos/org/api/issues?state=all&sort=updated&direction=desc&per_page=100&page=1"))
            .andRespond(withSuccess("""
                [
                  {"number":10,"title":"PR returned on issues endpoint","state":"closed","updated_at":"2026-11-03T10:00:00Z","pull_request":{"url":"..."}},
                  {"number":42,"title":"Real bug","body":"stack trace","state":"open","updated_at":"2026-11-04T08:00:00Z","html_url":"https://github.com/org/api/issues/42","user":{"login":"alice"},"assignee":null,"labels":[{"name":"bug"}],"closed_at":null}
                ]
                """, MediaType.APPLICATION_JSON).headers(lastHeaders));

        GitHubSyncSnapshot snapshot = client.fetchRepositorySnapshot("org/api", "gh-token");
        assertEquals(2, snapshot.branchesCount());
        assertEquals(java.util.List.of("main", "develop"), snapshot.branchNames());
        assertEquals(2, snapshot.commits().size());
        assertEquals(120, snapshot.commits().get(0).additions());
        assertEquals(30, snapshot.commits().get(0).deletions());
        assertEquals(2, snapshot.commits().get(0).changedFiles());
        assertEquals(45, snapshot.commits().get(1).additions());
        assertEquals(10, snapshot.commits().get(1).deletions());
        assertEquals(1, snapshot.commits().get(1).changedFiles());
        assertEquals(2, snapshot.pullRequests().size());
        assertNotNull(snapshot.pullRequests().get(0).githubCreatedAt());
        assertEquals(PullRequestState.MERGED, snapshot.pullRequests().get(0).state());
        assertEquals(220, snapshot.pullRequests().get(0).additions());
        assertEquals(40, snapshot.pullRequests().get(0).deletions());
        assertEquals(7, snapshot.pullRequests().get(0).reviewCommentsCount());
        assertEquals(PullRequestState.DRAFT, snapshot.pullRequests().get(1).state());
        assertEquals(18, snapshot.pullRequests().get(1).additions());
        assertEquals(1, snapshot.pullRequests().get(1).reviewCommentsCount());
        assertEquals(1, snapshot.issues().size());
        assertEquals(42, snapshot.issues().get(0).number());
        assertEquals(IssueStatus.OPEN, snapshot.issues().get(0).status());
        server.verify();
    }

    @Test
    void getJsonEntity_ShouldHandle401ExpiredTokenAnd403RateLimitExceeded() {
        server.expect(requestTo("https://api.github.test/user"))
            .andRespond(withUnauthorizedRequest());

        HttpHeaders rateHeaders = new HttpHeaders();
        rateHeaders.add("X-RateLimit-Limit", "60");
        rateHeaders.add("X-RateLimit-Remaining", "0");
        rateHeaders.add("X-RateLimit-Reset", "1796201000");

        server.expect(requestTo("https://api.github.test/repos/org/private"))
            .andRespond(withStatus(HttpStatus.FORBIDDEN).headers(rateHeaders));

        ExternalIntegrationException unauth = assertThrows(
            ExternalIntegrationException.class,
            () -> client.fetchAuthenticatedUser("expired-token")
        );
        assertTrue(unauth.getMessage().contains("invalid or expired"));

        ExternalIntegrationException rateEx = assertThrows(
            ExternalIntegrationException.class,
            () -> client.fetchRepositorySnapshot("org/private", null)
        );
        assertTrue(rateEx.getMessage().contains("rate limit exceeded"));
        server.verify();
    }

    @Test
    void fetchRepositorySnapshot_ShouldPreBlockSameScopeAfterPrimary403AndIsolateDifferentToken() {
        Instant futureReset = Instant.now().plusSeconds(1200);
        HttpHeaders rateHeaders = new HttpHeaders();
        rateHeaders.add("X-RateLimit-Limit", "60");
        rateHeaders.add("X-RateLimit-Remaining", "0");
        rateHeaders.add("X-RateLimit-Reset", String.valueOf(futureReset.getEpochSecond()));

        server.expect(requestTo("https://api.github.test/repos/org/repo-a"))
            .andRespond(withStatus(HttpStatus.FORBIDDEN).headers(rateHeaders)
                .body("{\"message\":\"API rate limit exceeded for 1.2.3.4.\"}")
                .contentType(MediaType.APPLICATION_JSON));

        server.expect(requestTo("https://api.github.test/repos/org/repo-b"))
            .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer valid-user-token"))
            .andRespond(withSuccess("""
                {"owner":{"login":"org"},"default_branch":"main","language":"Java","description":"Repo B","private":false,"stargazers_count":5,"forks_count":1,"open_issues_count":0}
                """, MediaType.APPLICATION_JSON));
        server.expect(requestTo("https://api.github.test/repos/org/repo-b/branches?per_page=100&page=1"))
            .andRespond(withSuccess("[{\"name\":\"main\"}]", MediaType.APPLICATION_JSON));
        server.expect(requestTo("https://api.github.test/repos/org/repo-b/commits?per_page=100&page=1"))
            .andRespond(withSuccess("[]", MediaType.APPLICATION_JSON));
        server.expect(requestTo("https://api.github.test/repos/org/repo-b/pulls?state=all&sort=updated&direction=desc&per_page=100&page=1"))
            .andRespond(withSuccess("[]", MediaType.APPLICATION_JSON));
        server.expect(requestTo("https://api.github.test/repos/org/repo-b/issues?state=all&sort=updated&direction=desc&per_page=100&page=1"))
            .andRespond(withSuccess("[]", MediaType.APPLICATION_JSON));

        // 1. Primary 403 triggers GitHubRateLimitException immediately without retrying
        GitHubRateLimitException ex = assertThrows(
            GitHubRateLimitException.class,
            () -> client.fetchRepositorySnapshot("org/repo-a", null)
        );
        assertFalse(ex.isSecondaryLimit());
        assertNotNull(ex.getRetryAt());

        // 2. Second anonymous request fails fast via pre-flight WITHOUT hitting MockRestServiceServer
        assertThrows(GitHubRateLimitException.class, () -> client.fetchRepositorySnapshot("org/repo-c", null));

        // 3. Authenticated caller has isolated scope and succeeds normally
        GitHubSyncSnapshot snapB = client.fetchRepositorySnapshot("org/repo-b", "valid-user-token");
        assertEquals("Repo B", snapB.description());
        server.verify();
    }

    @Test
    void fetchRepositorySnapshot_ShouldHandle403SecondaryRateLimitAnd429WithRetryAfter() {
        HttpHeaders secondaryHeaders = new HttpHeaders();
        secondaryHeaders.add("X-RateLimit-Limit", "5000");
        secondaryHeaders.add("X-RateLimit-Remaining", "4980");
        secondaryHeaders.add(HttpHeaders.RETRY_AFTER, "90");

        server.expect(requestTo("https://api.github.test/repos/org/sec"))
            .andRespond(withStatus(HttpStatus.FORBIDDEN).headers(secondaryHeaders)
                .body("{\"message\":\"You have exceeded a secondary rate limit.\"}")
                .contentType(MediaType.APPLICATION_JSON));

        GitHubRateLimitException secEx = assertThrows(
            GitHubRateLimitException.class,
            () -> client.fetchRepositorySnapshot("org/sec", "token-sec")
        );
        assertTrue(secEx.isSecondaryLimit());
        assertNotNull(secEx.getRetryAt());
        assertTrue(secEx.getRetryAt().isAfter(Instant.now().plusSeconds(70)));
        server.verify();
        server.reset();

        HttpHeaders headers429 = new HttpHeaders();
        headers429.add(HttpHeaders.RETRY_AFTER, "45");
        server.expect(requestTo("https://api.github.test/repos/org/too-many"))
            .andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS).headers(headers429));

        GitHubRateLimitException ex429 = assertThrows(
            GitHubRateLimitException.class,
            () -> client.fetchRepositorySnapshot("org/too-many", "token-429")
        );
        assertEquals(429, ex429.getUpstreamStatus());
        assertTrue(ex429.getRetryAt().isAfter(Instant.now().plusSeconds(30)));
        server.verify();
    }

    @Test
    void fetchRepositorySnapshot_ShouldSupportIncrementalCursorsSkipKnownDetailsAndAbortOn401() {
        Instant commitCursor = Instant.parse("2026-12-01T10:00:00Z");
        Instant prCursor = Instant.parse("2026-12-02T10:00:00Z");
        Instant issueCursor = Instant.parse("2026-12-03T10:00:00Z");

        GitHubSyncCursor cursor = new GitHubSyncCursor(
            commitCursor,
            prCursor,
            issueCursor,
            Set.of("known-sha-1"),
            Set.of("known-sha-1"),
            Set.of(10),
            Map.of(10, Instant.parse("2026-12-02T09:00:00Z"))
        );

        server.expect(requestTo("https://api.github.test/repos/org/inc"))
            .andRespond(withSuccess("{\"owner\":{\"login\":\"org\"},\"default_branch\":\"main\"}", MediaType.APPLICATION_JSON));
        server.expect(requestTo("https://api.github.test/repos/org/inc/branches?per_page=100&page=1"))
            .andRespond(withSuccess("[{\"name\":\"main\"}]", MediaType.APPLICATION_JSON));
        server.expect(requestTo("https://api.github.test/repos/org/inc/commits?per_page=100&page=1&since=2026-12-01T10:00:00Z"))
            .andRespond(withSuccess("""
                [
                  {"sha":"known-sha-1","commit":{"message":"old","author":{"name":"A","email":"a@b.io","date":"2026-12-01T10:00:00Z"}}},
                  {"sha":"new-sha-2","commit":{"message":"new","author":{"name":"B","email":"b@b.io","date":"2026-12-04T12:00:00Z"}}}
                ]
                """, MediaType.APPLICATION_JSON));
        // Only new-sha-2 fetches commit detail (known-sha-1 skipped)
        server.expect(requestTo("https://api.github.test/repos/org/inc/commits/new-sha-2"))
            .andRespond(withSuccess("{\"stats\":{\"additions\":12,\"deletions\":3},\"files\":[{\"filename\":\"X.java\"}]}", MediaType.APPLICATION_JSON));

        // Pulls page 1 contains one newer merged terminal PR (#10 -> already enriched terminal so detail skipped) + stops on PR #9 (<= cursor)
        server.expect(requestTo("https://api.github.test/repos/org/inc/pulls?state=all&sort=updated&direction=desc&per_page=100&page=1"))
            .andRespond(withSuccess("""
                [
                  {"number":10,"title":"PR 10","state":"closed","updated_at":"2026-12-04T11:00:00Z","merged_at":"2026-12-04T11:00:00Z","head":{"ref":"f"},"base":{"ref":"main"},"user":{"login":"a"}},
                  {"number":9,"title":"PR 9 Old","state":"closed","updated_at":"2026-12-01T08:00:00Z","head":{"ref":"old"},"base":{"ref":"main"},"user":{"login":"a"}}
                ]
                """, MediaType.APPLICATION_JSON));
        server.expect(requestTo("https://api.github.test/repos/org/inc/issues?state=all&sort=updated&direction=desc&per_page=100&page=1&since=2026-12-03T10:00:00Z"))
            .andRespond(withSuccess("[]", MediaType.APPLICATION_JSON));

        GitHubSyncSnapshot incSnapshot = client.fetchRepositorySnapshot("org/inc", "tok-inc", cursor, null);
        assertEquals(2, incSnapshot.commits().size());
        assertEquals(1, incSnapshot.pullRequests().size());
        assertEquals(10, incSnapshot.pullRequests().get(0).number());
        assertEquals(Instant.parse("2026-12-04T12:00:00Z"), incSnapshot.stageOutcome().maxCommitAt());
        server.verify();
    }

    @Test
    void fetchRepositorySnapshot_ShouldThrowPartialSyncOnLaterStageRateLimitAndRetryTransient5xx() {
        server.expect(requestTo("https://api.github.test/repos/org/partial"))
            .andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE));
        server.expect(requestTo("https://api.github.test/repos/org/partial"))
            .andRespond(withSuccess("{\"owner\":{\"login\":\"org\"},\"default_branch\":\"main\"}", MediaType.APPLICATION_JSON));
        server.expect(requestTo("https://api.github.test/repos/org/partial/branches?per_page=100&page=1"))
            .andRespond(withSuccess("[{\"name\":\"main\"}]", MediaType.APPLICATION_JSON));
        server.expect(requestTo("https://api.github.test/repos/org/partial/commits?per_page=100&page=1"))
            .andRespond(withSuccess("""
                [{"sha":"sha-ok","commit":{"message":"ok","author":{"name":"A","email":"a@b.io","date":"2026-12-05T10:00:00Z"}},"stats":{"additions":5,"deletions":1},"files":[{"filename":"A.java"}]}]
                """, MediaType.APPLICATION_JSON));
        server.expect(requestTo("https://api.github.test/repos/org/partial/pulls?state=all&sort=updated&direction=desc&per_page=100&page=1"))
            .andRespond(withSuccess("[]", MediaType.APPLICATION_JSON));

        HttpHeaders limitHeaders = new HttpHeaders();
        limitHeaders.add("X-RateLimit-Remaining", "0");
        limitHeaders.add("X-RateLimit-Reset", String.valueOf(Instant.now().plusSeconds(600).getEpochSecond()));
        server.expect(requestTo("https://api.github.test/repos/org/partial/issues?state=all&sort=updated&direction=desc&per_page=100&page=1"))
            .andRespond(withStatus(HttpStatus.FORBIDDEN).headers(limitHeaders));

        GitHubPartialSyncException partialEx = assertThrows(
            GitHubPartialSyncException.class,
            () -> client.fetchRepositorySnapshot("org/partial", "tok-partial")
        );
        assertTrue(partialEx.isRateLimited());
        assertTrue(partialEx.getPartialSnapshot().stageOutcome().commitsSucceeded());
        assertTrue(partialEx.getPartialSnapshot().stageOutcome().pullRequestsSucceeded());
        assertFalse(partialEx.getPartialSnapshot().stageOutcome().issuesSucceeded());
        assertEquals(1, partialEx.getPartialSnapshot().commits().size());
        server.verify();
        server.reset();

        // 401 inside commit detail enrichment aborts immediately rather than retrying/swallowing
        server.expect(requestTo("https://api.github.test/repos/org/unauth"))
            .andRespond(withSuccess("{\"owner\":{\"login\":\"org\"},\"default_branch\":\"main\"}", MediaType.APPLICATION_JSON));
        server.expect(requestTo("https://api.github.test/repos/org/unauth/branches?per_page=100&page=1"))
            .andRespond(withSuccess("[{\"name\":\"main\"}]", MediaType.APPLICATION_JSON));
        server.expect(requestTo("https://api.github.test/repos/org/unauth/commits?per_page=100&page=1"))
            .andRespond(withSuccess("""
                [
                  {"sha":"s1","commit":{"message":"m1","author":{"name":"A","email":"a@b.io","date":"2026-12-05T10:00:00Z"}}},
                  {"sha":"s2","commit":{"message":"m2","author":{"name":"A","email":"a@b.io","date":"2026-12-05T11:00:00Z"}}}
                ]
                """, MediaType.APPLICATION_JSON));
        server.expect(requestTo("https://api.github.test/repos/org/unauth/commits/s1"))
            .andRespond(withUnauthorizedRequest());

        ExternalIntegrationException unauthEx = assertThrows(
            ExternalIntegrationException.class,
            () -> client.fetchRepositorySnapshot("org/unauth", "expired-tok")
        );
        assertTrue(unauthEx.getMessage().contains("invalid or expired"));
        server.verify();
    }

    @Test
    void restClientConfigAndTimeouts_ShouldTranslateTimeoutsSafelyWithoutExposingCredentials() {
        RestClientConfig restClientConfig = new RestClientConfig(props);
        assertNotNull(restClientConfig.restClientBuilder());

        ClientHttpRequestFactory timeoutFactory = (uri, httpMethod) -> {
            throw new SocketTimeoutException("Read timed out while calling " + uri);
        };
        GitHubIntegrationClient timeoutClient = new GitHubIntegrationClient(
            RestClient.builder().requestFactory(timeoutFactory), props
        );

        ExternalIntegrationException apiTimeout = assertThrows(
            ExternalIntegrationException.class,
            () -> timeoutClient.fetchRemoteRepositories("gho_secret_token_value", "spring", 1, 10, Set.of())
        );
        assertTrue(apiTimeout.getMessage().contains("timed out"));
        assertFalse(apiTimeout.getMessage().contains("gho_secret_token_value"));

        ExternalIntegrationException oauthTimeout = assertThrows(
            ExternalIntegrationException.class,
            () -> timeoutClient.exchangeCodeForToken("secret-code-123")
        );
        assertTrue(oauthTimeout.getMessage().contains("timed out"));
        assertFalse(oauthTimeout.getMessage().contains("client-secret-456"));
        assertFalse(oauthTimeout.getMessage().contains("secret-code-123"));
    }
}
