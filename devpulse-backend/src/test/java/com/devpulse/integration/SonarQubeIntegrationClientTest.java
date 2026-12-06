package com.devpulse.integration;

import com.devpulse.config.AppProperties;
import com.devpulse.entity.enums.CodeIssueCategory;
import com.devpulse.entity.enums.CodeIssueSeverity;
import com.devpulse.entity.enums.QualityGateStatus;
import com.devpulse.exception.BadRequestException;
import com.devpulse.exception.ExternalIntegrationException;
import com.devpulse.exception.TooManyRequestsException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.net.SocketTimeoutException;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.*;
import static org.springframework.test.web.client.response.MockRestResponseCreators.*;

class SonarQubeIntegrationClientTest {

    private AppProperties props;
    private RestClient.Builder builder;
    private MockRestServiceServer server;
    private SonarQubeIntegrationClient client;

    @BeforeEach
    void setUp() {
        props = new AppProperties();
        props.getSonarqube().setUrl("https://sonar.test");
        props.getSonarqube().setToken("sonar-env-token-xyz");

        builder = RestClient.builder();
        server = MockRestServiceServer.bindTo(builder).build();
        client = new SonarQubeIntegrationClient(builder, props);
    }

    @Test
    void fetchProjectAnalysis_ShouldParseMeasuresQualityGateAndIssues_AndKeepMissingCoverageNull() {
        server.expect(requestTo(containsString("https://sonar.test/api/measures/component?component=devpulse-core")))
            .andExpect(method(HttpMethod.GET))
            .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer sonar-env-token-xyz"))
            .andRespond(withSuccess("""
                {
                  "component": {
                    "key": "devpulse-core",
                    "measures": [
                      {"metric": "bugs", "value": "2"},
                      {"metric": "vulnerabilities", "value": "1"},
                      {"metric": "code_smells", "value": "7"},
                      {"metric": "duplicated_lines_density", "value": "3.4"},
                      {"metric": "duplicated_lines", "value": "42"},
                      {"metric": "sqale_index", "value": "125"},
                      {"metric": "sqale_rating", "value": "1.0"},
                      {"metric": "reliability_rating", "value": "2.0"},
                      {"metric": "security_rating", "value": "3.0"},
                      {"metric": "ncloc", "value": "4800"}
                    ]
                  }
                }
                """, MediaType.APPLICATION_JSON));

        server.expect(requestTo(containsString("https://sonar.test/api/qualitygates/project_status?projectKey=devpulse-core")))
            .andExpect(method(HttpMethod.GET))
            .andRespond(withSuccess("""
                {"projectStatus": {"status": "OK"}}
                """, MediaType.APPLICATION_JSON));

        server.expect(requestTo(containsString("https://sonar.test/api/project_analyses/search?project=devpulse-core")))
            .andExpect(method(HttpMethod.GET))
            .andRespond(withSuccess("""
                {"analyses": [{"key": "A1", "date": "2026-12-01T10:15:30+0000"}]}
                """, MediaType.APPLICATION_JSON));

        server.expect(requestTo(containsString("https://sonar.test/api/issues/search?componentKeys=devpulse-core")))
            .andExpect(method(HttpMethod.GET))
            .andRespond(withSuccess("""
                {
                  "total": 1,
                  "issues": [
                    {
                      "key": "AY_ISSUE_1",
                      "rule": "java:S2077",
                      "severity": "CRITICAL",
                      "type": "VULNERABILITY",
                      "component": "devpulse-core:src/main/java/com/devpulse/QueryHelper.java",
                      "line": 44,
                      "message": "Use parameterized SQL queries",
                      "effort": "1h 30min",
                      "creationDate": "2026-11-28T08:00:00Z",
                      "updateDate": "2026-12-01T10:15:30Z"
                    }
                  ]
                }
                """, MediaType.APPLICATION_JSON));

        SonarQubeSnapshot snapshot = client.fetchProjectAnalysis(null, "devpulse-core", null, null, null);

        assertEquals("devpulse-core", snapshot.projectKey());
        assertEquals(QualityGateStatus.PASSED, snapshot.qualityGateStatus());
        assertEquals(2, snapshot.bugs());
        assertEquals(1, snapshot.vulnerabilities());
        assertEquals(7, snapshot.codeSmells());
        assertEquals(3.4, snapshot.duplicationPercentage());
        assertEquals(42, snapshot.duplicatedLines());
        assertEquals(4800, snapshot.linesOfCode());
        assertNull(snapshot.coveragePercentage());
        assertEquals(125, snapshot.technicalDebtMinutes());
        assertEquals("A", snapshot.maintainabilityRating());
        assertEquals("B", snapshot.reliabilityRating());
        assertEquals("C", snapshot.securityRating());
        assertEquals(1, snapshot.issues().size());
        assertEquals(90, snapshot.issues().get(0).remediationMinutes());
        assertEquals(CodeIssueCategory.VULNERABILITY, snapshot.issues().get(0).category());
        assertEquals(CodeIssueSeverity.CRITICAL, snapshot.issues().get(0).severity());
        assertEquals("Java", snapshot.issues().get(0).language());
        server.verify();
    }

    @Test
    void fetchProjectAnalysis_ShouldThrowExternalIntegrationException_OnAuthFailureOrMissingProject() {
        server.expect(requestTo(containsString("https://sonar.test/api/measures/component")))
            .andRespond(withUnauthorizedRequest());

        ExternalIntegrationException authEx = assertThrows(ExternalIntegrationException.class,
            () -> client.fetchProjectAnalysis(null, "devpulse-core", null, null, "bad-token"));
        assertTrue(authEx.getMessage().toLowerCase().contains("authentication"));
        assertFalse(authEx.getMessage().contains("bad-token"));

        RestClient.Builder missingBuilder = RestClient.builder();
        MockRestServiceServer missingServer = MockRestServiceServer.bindTo(missingBuilder).build();
        SonarQubeIntegrationClient missingClient = new SonarQubeIntegrationClient(missingBuilder, props);
        missingServer.expect(requestTo(containsString("https://sonar.test/api/measures/component")))
            .andRespond(withResourceNotFound());

        ExternalIntegrationException notFoundEx = assertThrows(ExternalIntegrationException.class,
            () -> missingClient.fetchProjectAnalysis(null, "unknown-key", null, null, null));
        assertTrue(notFoundEx.getMessage().contains("unknown-key"));
    }

    @Test
    void fetchProjectAnalysis_ShouldThrowTooManyRequests_OnRateLimit_AndHandleUnavailableServer() {
        server.expect(requestTo(containsString("https://sonar.test/api/measures/component")))
            .andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS));

        assertThrows(TooManyRequestsException.class,
            () -> client.fetchProjectAnalysis(null, "devpulse-core", null, null, null));

        RestClient.Builder timeoutBuilder = RestClient.builder();
        MockRestServiceServer timeoutServer = MockRestServiceServer.bindTo(timeoutBuilder).build();
        SonarQubeIntegrationClient timeoutClient = new SonarQubeIntegrationClient(timeoutBuilder, props);
        timeoutServer.expect(requestTo(containsString("https://sonar.test/api/measures/component")))
            .andRespond(request -> {
                throw new SocketTimeoutException("connect timed out");
            });

        assertThrows(ExternalIntegrationException.class,
            () -> timeoutClient.fetchProjectAnalysis(null, "devpulse-core", null, null, null));
    }

    @Test
    void fetchProjectAnalysis_ShouldRejectMissingTokenOrUnsafeUrl() {
        props.getSonarqube().setToken("");
        assertThrows(BadRequestException.class,
            () -> client.fetchProjectAnalysis("https://sonar.test", "devpulse-core", null, null, null));
        assertThrows(BadRequestException.class,
            () -> client.fetchProjectAnalysis("http://169.254.169.254", "devpulse-core", null, null, "tok"));
    }
}
