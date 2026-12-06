package com.devpulse.integration;

import com.devpulse.config.AppProperties;
import com.devpulse.entity.enums.CodeIssueCategory;
import com.devpulse.entity.enums.CodeIssueSeverity;
import com.devpulse.entity.enums.CodeIssueStatus;
import com.devpulse.entity.enums.QualityGateStatus;
import com.devpulse.exception.BadRequestException;
import com.devpulse.exception.ExternalIntegrationException;
import com.devpulse.exception.TooManyRequestsException;
import com.fasterxml.jackson.databind.JsonNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.util.UriUtils;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Component
public class SonarQubeIntegrationClient {

    private static final Logger log = LoggerFactory.getLogger(SonarQubeIntegrationClient.class);
    private static final String METRIC_KEYS = String.join(",",
        "bugs", "vulnerabilities", "code_smells", "duplicated_lines_density",
        "duplicated_lines", "coverage", "sqale_index", "sqale_rating",
        "reliability_rating", "security_rating", "ncloc", "alert_status");
    private static final Pattern EFFORT_PATTERN = Pattern.compile("(\\d+)\\s*(d|h|min)", Pattern.CASE_INSENSITIVE);
    private static final int MAX_ISSUE_PAGES = 5;

    private final RestClient.Builder restClientBuilder;
    private final AppProperties appProperties;

    public SonarQubeIntegrationClient(RestClient.Builder restClientBuilder, AppProperties appProperties) {
        this.restClientBuilder = restClientBuilder;
        this.appProperties = appProperties;
    }

    public SonarQubeSnapshot fetchProjectAnalysis(
            String serverUrl,
            String projectKey,
            String organization,
            String branchName,
            String token
    ) {
        String effectiveUrl = normalizeAndValidateServerUrl(
            StringUtils.hasText(serverUrl) ? serverUrl : appProperties.getSonarqube().getUrl()
        );
        if (!StringUtils.hasText(projectKey)) {
            throw new BadRequestException("SonarQube project key is required");
        }
        String effectiveToken = StringUtils.hasText(token) ? token.trim() : appProperties.getSonarqube().getToken();
        if (!StringUtils.hasText(effectiveToken)) {
            throw new BadRequestException(
                "SonarQube authentication token is not configured. Set SONARQUBE_TOKEN or save an integration token."
            );
        }

        RestClient client = restClientBuilder
            .baseUrl(effectiveUrl)
            .defaultHeader(HttpHeaders.ACCEPT, MediaType.APPLICATION_JSON_VALUE)
            .defaultHeader(HttpHeaders.USER_AGENT, "DevPulse-Backend/1.0")
            .build();

        String encodedKey = UriUtils.encodeQueryParam(projectKey.trim(), StandardCharsets.UTF_8);
        String branchQuery = StringUtils.hasText(branchName)
            ? "&branch=" + UriUtils.encodeQueryParam(branchName.trim(), StandardCharsets.UTF_8)
            : "";

        JsonNode measuresRoot = getJson(
            client,
            "/api/measures/component?component=" + encodedKey + "&metricKeys=" + METRIC_KEYS + branchQuery,
            effectiveToken,
            projectKey
        );
        Map<String, String> measures = extractMeasures(measuresRoot.path("component").path("measures"));

        QualityGateStatus gateStatus = fetchQualityGateStatus(client, encodedKey, branchQuery, effectiveToken, projectKey, measures);
        Instant analyzedAt = fetchLastAnalysisTimestamp(client, encodedKey, branchQuery, effectiveToken, projectKey);
        List<SonarQubeSnapshot.SonarIssueData> issues = fetchIssues(client, encodedKey, branchQuery, effectiveToken, projectKey);

        return new SonarQubeSnapshot(
            projectKey.trim(),
            StringUtils.hasText(branchName) ? branchName.trim() : null,
            gateStatus,
            parseIntOrNull(measures.get("bugs")),
            parseIntOrNull(measures.get("vulnerabilities")),
            parseIntOrNull(measures.get("code_smells")),
            parseDoubleOrNull(measures.get("duplicated_lines_density")),
            parseIntOrNull(measures.get("duplicated_lines")),
            parseIntOrNull(measures.get("ncloc")),
            parseDoubleOrNull(measures.get("coverage")),
            parseIntOrNull(measures.get("sqale_index")),
            mapSonarRating(measures.get("sqale_rating")),
            mapSonarRating(measures.get("reliability_rating")),
            mapSonarRating(measures.get("security_rating")),
            analyzedAt != null ? analyzedAt : Instant.now(),
            issues
        );
    }

    private QualityGateStatus fetchQualityGateStatus(
            RestClient client,
            String encodedKey,
            String branchQuery,
            String token,
            String projectKey,
            Map<String, String> measures
    ) {
        try {
            JsonNode gateRoot = getJson(
                client,
                "/api/qualitygates/project_status?projectKey=" + encodedKey + branchQuery,
                token,
                projectKey
            );
            String status = gateRoot.path("projectStatus").path("status").asText("");
            return mapQualityGateStatus(status);
        } catch (ExternalIntegrationException ex) {
            return mapQualityGateStatus(measures.get("alert_status"));
        }
    }

    private Instant fetchLastAnalysisTimestamp(
            RestClient client,
            String encodedKey,
            String branchQuery,
            String token,
            String projectKey
    ) {
        try {
            JsonNode root = getJson(
                client,
                "/api/project_analyses/search?project=" + encodedKey + "&ps=1" + branchQuery,
                token,
                projectKey
            );
            JsonNode analyses = root.path("analyses");
            if (analyses.isArray() && !analyses.isEmpty()) {
                return parseTimestamp(analyses.get(0).path("date").asText(null));
            }
        } catch (RuntimeException ex) {
            log.debug("Unable to fetch SonarQube analysis history for {}: {}", projectKey, ex.getMessage());
        }
        return null;
    }

    private List<SonarQubeSnapshot.SonarIssueData> fetchIssues(
            RestClient client,
            String encodedKey,
            String branchQuery,
            String token,
            String projectKey
    ) {
        List<SonarQubeSnapshot.SonarIssueData> results = new ArrayList<>();
        for (int page = 1; page <= MAX_ISSUE_PAGES; page++) {
            JsonNode root = getJson(
                client,
                "/api/issues/search?componentKeys=" + encodedKey + "&resolved=false&ps=100&p=" + page + branchQuery,
                token,
                projectKey
            );
            JsonNode issues = root.path("issues");
            if (!issues.isArray() || issues.isEmpty()) {
                break;
            }
            for (JsonNode node : issues) {
                String externalKey = node.path("key").asText("");
                if (!StringUtils.hasText(externalKey)) {
                    continue;
                }
                String component = node.path("component").asText("");
                String filePath = component.contains(":") ? component.substring(component.indexOf(':') + 1) : component;
                Integer line = node.hasNonNull("line") ? node.path("line").asInt() : null;
                String ruleId = node.path("rule").asText(null);
                String message = node.path("message").asText("SonarQube issue");
                Integer effortMinutes = parseSonarEffortMinutes(node.path("effort").asText(node.path("debt").asText(null)));
                Instant created = parseTimestamp(node.path("creationDate").asText(null));
                Instant updated = parseTimestamp(node.path("updateDate").asText(null));

                results.add(new SonarQubeSnapshot.SonarIssueData(
                    externalKey,
                    ruleId,
                    truncate(message, 255),
                    truncate(message, 4000),
                    truncate(filePath, 500),
                    line,
                    inferLanguage(ruleId, filePath),
                    mapCategory(node.path("type").asText("")),
                    mapSeverity(node.path("severity").asText("")),
                    CodeIssueStatus.OPEN,
                    effortMinutes,
                    effortMinutes != null,
                    created != null ? created : Instant.now(),
                    updated != null ? updated : (created != null ? created : Instant.now())
                ));
            }
            int total = root.path("total").asInt(results.size());
            if (results.size() >= total || issues.size() < 100) {
                break;
            }
        }
        return results;
    }

    private JsonNode getJson(RestClient client, String uri, String token, String projectKey) {
        try {
            JsonNode body = client.get()
                .uri(uri)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                .retrieve()
                .body(JsonNode.class);
            if (body == null) {
                throw new ExternalIntegrationException("Empty response from SonarQube server");
            }
            return body;
        } catch (HttpClientErrorException.Unauthorized | HttpClientErrorException.Forbidden ex) {
            throw new ExternalIntegrationException("SonarQube authentication failed. Check the configured token permissions.");
        } catch (HttpClientErrorException.NotFound ex) {
            throw new ExternalIntegrationException("SonarQube project '" + projectKey + "' was not found.");
        } catch (HttpClientErrorException.TooManyRequests ex) {
            throw new TooManyRequestsException("SonarQube API rate limit exceeded. Please retry later.");
        } catch (HttpClientErrorException ex) {
            if (ex.getStatusCode().value() == 429) {
                throw new TooManyRequestsException("SonarQube API rate limit exceeded. Please retry later.");
            }
            throw new ExternalIntegrationException("SonarQube request failed (HTTP " + ex.getStatusCode().value() + ").");
        } catch (HttpServerErrorException ex) {
            throw new ExternalIntegrationException("SonarQube server returned HTTP " + ex.getStatusCode().value() + ".");
        } catch (ResourceAccessException ex) {
            throw new ExternalIntegrationException("Unable to reach SonarQube server: connection failed or timed out.");
        } catch (RestClientException ex) {
            throw new ExternalIntegrationException("Unexpected error communicating with SonarQube server.");
        }
    }

    private String normalizeAndValidateServerUrl(String rawUrl) {
        if (!StringUtils.hasText(rawUrl)) {
            throw new BadRequestException("SonarQube server URL is not configured");
        }
        String trimmed = rawUrl.trim();
        while (trimmed.endsWith("/")) {
            trimmed = trimmed.substring(0, trimmed.length() - 1);
        }
        URI parsed;
        try {
            parsed = URI.create(trimmed);
        } catch (IllegalArgumentException ex) {
            throw new BadRequestException("Invalid SonarQube server URL");
        }
        String scheme = parsed.getScheme() != null ? parsed.getScheme().toLowerCase(Locale.ROOT) : "";
        String host = parsed.getHost() != null ? parsed.getHost().toLowerCase(Locale.ROOT) : "";
        if (!("http".equals(scheme) || "https".equals(scheme)) || !StringUtils.hasText(host)) {
            throw new BadRequestException("SonarQube server URL must use http or https with a valid host");
        }
        if ("169.254.169.254".equals(host) || host.startsWith("169.254.")) {
            throw new BadRequestException("SonarQube server URL host is not allowed");
        }
        return trimmed;
    }

    private Map<String, String> extractMeasures(JsonNode measuresNode) {
        Map<String, String> map = new HashMap<>();
        if (measuresNode != null && measuresNode.isArray()) {
            for (JsonNode m : measuresNode) {
                String metric = m.path("metric").asText(null);
                String value = m.path("value").asText(null);
                if (metric != null && value != null) {
                    map.put(metric, value);
                }
            }
        }
        return map;
    }

    public static QualityGateStatus mapQualityGateStatus(String raw) {
        if (!StringUtils.hasText(raw)) {
            return QualityGateStatus.NOT_EVALUATED;
        }
        return switch (raw.trim().toUpperCase(Locale.ROOT)) {
            case "OK", "PASSED" -> QualityGateStatus.PASSED;
            case "ERROR", "FAILED", "WARN" -> QualityGateStatus.FAILED;
            default -> QualityGateStatus.NOT_EVALUATED;
        };
    }

    public static String mapSonarRating(String raw) {
        if (!StringUtils.hasText(raw)) {
            return null;
        }
        return switch (raw.trim()) {
            case "1", "1.0", "A" -> "A";
            case "2", "2.0", "B" -> "B";
            case "3", "3.0", "C" -> "C";
            case "4", "4.0", "D" -> "D";
            case "5", "5.0", "E" -> "E";
            default -> null;
        };
    }

    public static Integer parseSonarEffortMinutes(String effort) {
        if (!StringUtils.hasText(effort)) {
            return null;
        }
        Matcher matcher = EFFORT_PATTERN.matcher(effort);
        int totalMinutes = 0;
        boolean matched = false;
        while (matcher.find()) {
            matched = true;
            int amount = Integer.parseInt(matcher.group(1));
            String unit = matcher.group(2).toLowerCase(Locale.ROOT);
            switch (unit) {
                case "d" -> totalMinutes += amount * 8 * 60;
                case "h" -> totalMinutes += amount * 60;
                case "min" -> totalMinutes += amount;
                default -> {
                }
            }
        }
        return matched ? totalMinutes : null;
    }

    private CodeIssueCategory mapCategory(String type) {
        return switch (type.toUpperCase(Locale.ROOT)) {
            case "BUG" -> CodeIssueCategory.BUG;
            case "VULNERABILITY" -> CodeIssueCategory.VULNERABILITY;
            case "SECURITY_HOTSPOT" -> CodeIssueCategory.SECURITY_HOTSPOT;
            default -> CodeIssueCategory.CODE_SMELL;
        };
    }

    private CodeIssueSeverity mapSeverity(String severity) {
        return switch (severity.toUpperCase(Locale.ROOT)) {
            case "BLOCKER", "CRITICAL" -> CodeIssueSeverity.CRITICAL;
            case "MAJOR" -> CodeIssueSeverity.HIGH;
            case "MINOR" -> CodeIssueSeverity.MEDIUM;
            case "INFO" -> CodeIssueSeverity.INFORMATIONAL;
            default -> CodeIssueSeverity.LOW;
        };
    }

    private String inferLanguage(String ruleId, String filePath) {
        if (StringUtils.hasText(ruleId) && ruleId.contains(":")) {
            String prefix = ruleId.substring(0, ruleId.indexOf(':')).toLowerCase(Locale.ROOT);
            return switch (prefix) {
                case "java" -> "Java";
                case "js" -> "JavaScript";
                case "ts" -> "TypeScript";
                case "py" -> "Python";
                case "web", "html" -> "HTML";
                case "css" -> "CSS";
                case "xml" -> "XML";
                default -> StringUtils.capitalize(prefix);
            };
        }
        if (StringUtils.hasText(filePath)) {
            String lower = filePath.toLowerCase(Locale.ROOT);
            if (lower.endsWith(".java")) return "Java";
            if (lower.endsWith(".js") || lower.endsWith(".jsx")) return "JavaScript";
            if (lower.endsWith(".ts") || lower.endsWith(".tsx")) return "TypeScript";
            if (lower.endsWith(".py")) return "Python";
            if (lower.endsWith(".sql")) return "SQL";
        }
        return null;
    }

    private Integer parseIntOrNull(String value) {
        if (!StringUtils.hasText(value)) return null;
        try {
            return (int) Math.round(Double.parseDouble(value.trim()));
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private Double parseDoubleOrNull(String value) {
        if (!StringUtils.hasText(value)) return null;
        try {
            return Math.round(Double.parseDouble(value.trim()) * 100.0) / 100.0;
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private Instant parseTimestamp(String raw) {
        if (!StringUtils.hasText(raw)) return null;
        try {
            return OffsetDateTime.parse(raw).toInstant();
        } catch (Exception ex) {
            try {
                return Instant.parse(raw);
            } catch (Exception ignored) {
                return null;
            }
        }
    }

    private String truncate(String val, int max) {
        if (val == null || val.length() <= max) return val;
        return val.substring(0, max);
    }
}
