package com.devpulse.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

@Component
@ConfigurationProperties(prefix = "devpulse")
public class AppProperties {

    private final Security security = new Security();
    private final GitHub github = new GitHub();
    private final Health health = new Health();
    private final SonarQube sonarqube = new SonarQube();
    private final Workload workload = new Workload();
    private final Notifications notifications = new Notifications();
    private final Ai ai = new Ai();
    private final SecurityMonitoring securityMonitoring = new SecurityMonitoring();
    private final Reports reports = new Reports();
    private final DemoSeed demoSeed = new DemoSeed();

    public Security getSecurity() {
        return security;
    }

    public GitHub getGithub() {
        return github;
    }

    public Health getHealth() {
        return health;
    }

    public SonarQube getSonarqube() {
        return sonarqube;
    }

    public Workload getWorkload() {
        return workload;
    }

    public Notifications getNotifications() {
        return notifications;
    }

    public Ai getAi() {
        return ai;
    }

    public SecurityMonitoring getSecurityMonitoring() {
        return securityMonitoring;
    }

    public Reports getReports() {
        return reports;
    }

    public DemoSeed getDemoSeed() {
        return demoSeed;
    }

    public static class Security {
        private final Jwt jwt = new Jwt();
        private final Cors cors = new Cors();
        private final LoginRateLimit loginRateLimit = new LoginRateLimit();

        public Jwt getJwt() {
            return jwt;
        }

        public Cors getCors() {
            return cors;
        }

        public LoginRateLimit getLoginRateLimit() {
            return loginRateLimit;
        }
    }

    public static class Jwt {
        private String secret;
        private long expirationMs = 86400000L;

        public String getSecret() {
            return secret;
        }

        public void setSecret(String secret) {
            this.secret = secret;
        }

        public long getExpirationMs() {
            return expirationMs;
        }

        public void setExpirationMs(long expirationMs) {
            this.expirationMs = expirationMs;
        }
    }

    public static class Cors {
        private List<String> allowedOrigins = new ArrayList<>(List.of("http://localhost:3000", "http://localhost:5173"));

        public List<String> getAllowedOrigins() {
            return allowedOrigins;
        }

        public void setAllowedOrigins(List<String> allowedOrigins) {
            this.allowedOrigins = allowedOrigins;
        }
    }

    public static class LoginRateLimit {
        private int maxAttempts = 5;
        private long windowSeconds = 300L;
        private boolean trustProxyHeaders = false;

        public int getMaxAttempts() {
            return maxAttempts;
        }

        public void setMaxAttempts(int maxAttempts) {
            this.maxAttempts = maxAttempts;
        }

        public long getWindowSeconds() {
            return windowSeconds;
        }

        public void setWindowSeconds(long windowSeconds) {
            this.windowSeconds = windowSeconds;
        }

        public boolean isTrustProxyHeaders() {
            return trustProxyHeaders;
        }

        public void setTrustProxyHeaders(boolean trustProxyHeaders) {
            this.trustProxyHeaders = trustProxyHeaders;
        }
    }

    public static class GitHub {
        private String apiBaseUrl = "https://api.github.com";
        private String oauthBaseUrl = "https://github.com";
        private String token = "";
        private String tokenEncryptionKey = "";
        private String clientId = "";
        private String clientSecret = "";
        private String redirectUri = "http://localhost:5173/settings?github_oauth=callback";
        private boolean autoSyncEnabled = true;
        private long syncIntervalMs = 900000L;
        private int maxSyncPages = 3;
        private int connectTimeoutMs = 5000;
        private int readTimeoutMs = 15000;
        private int syncLockLeaseSeconds = 300;
        private int maxTransientRetries = 2;
        private long initialBackoffMs = 400L;
        private int secondaryRateLimitCooldownSeconds = 60;
        private int minRateLimitReserve = 5;

        public String getApiBaseUrl() {
            return apiBaseUrl;
        }

        public void setApiBaseUrl(String apiBaseUrl) {
            this.apiBaseUrl = apiBaseUrl;
        }

        public String getOauthBaseUrl() {
            return oauthBaseUrl;
        }

        public void setOauthBaseUrl(String oauthBaseUrl) {
            this.oauthBaseUrl = oauthBaseUrl;
        }

        public String getToken() {
            return token;
        }

        public void setToken(String token) {
            this.token = token;
        }

        public String getTokenEncryptionKey() {
            return tokenEncryptionKey;
        }

        public void setTokenEncryptionKey(String tokenEncryptionKey) {
            this.tokenEncryptionKey = tokenEncryptionKey;
        }

        public String getClientId() {
            return clientId;
        }

        public void setClientId(String clientId) {
            this.clientId = clientId;
        }

        public String getClientSecret() {
            return clientSecret;
        }

        public void setClientSecret(String clientSecret) {
            this.clientSecret = clientSecret;
        }

        public String getRedirectUri() {
            return redirectUri;
        }

        public void setRedirectUri(String redirectUri) {
            this.redirectUri = redirectUri;
        }

        public boolean isAutoSyncEnabled() {
            return autoSyncEnabled;
        }

        public void setAutoSyncEnabled(boolean autoSyncEnabled) {
            this.autoSyncEnabled = autoSyncEnabled;
        }

        public long getSyncIntervalMs() {
            return syncIntervalMs;
        }

        public void setSyncIntervalMs(long syncIntervalMs) {
            this.syncIntervalMs = syncIntervalMs;
        }

        public int getMaxSyncPages() {
            return maxSyncPages;
        }

        public void setMaxSyncPages(int maxSyncPages) {
            this.maxSyncPages = maxSyncPages;
        }

        public int getConnectTimeoutMs() {
            return connectTimeoutMs;
        }

        public void setConnectTimeoutMs(int connectTimeoutMs) {
            this.connectTimeoutMs = connectTimeoutMs;
        }

        public int getReadTimeoutMs() {
            return readTimeoutMs;
        }

        public void setReadTimeoutMs(int readTimeoutMs) {
            this.readTimeoutMs = readTimeoutMs;
        }

        public int getSyncLockLeaseSeconds() {
            return syncLockLeaseSeconds;
        }

        public void setSyncLockLeaseSeconds(int syncLockLeaseSeconds) {
            this.syncLockLeaseSeconds = syncLockLeaseSeconds;
        }

        public int getMaxTransientRetries() {
            return maxTransientRetries;
        }

        public void setMaxTransientRetries(int maxTransientRetries) {
            this.maxTransientRetries = maxTransientRetries;
        }

        public long getInitialBackoffMs() {
            return initialBackoffMs;
        }

        public void setInitialBackoffMs(long initialBackoffMs) {
            this.initialBackoffMs = initialBackoffMs;
        }

        public int getSecondaryRateLimitCooldownSeconds() {
            return secondaryRateLimitCooldownSeconds;
        }

        public void setSecondaryRateLimitCooldownSeconds(int secondaryRateLimitCooldownSeconds) {
            this.secondaryRateLimitCooldownSeconds = secondaryRateLimitCooldownSeconds;
        }

        public int getMinRateLimitReserve() {
            return minRateLimitReserve;
        }

        public void setMinRateLimitReserve(int minRateLimitReserve) {
            this.minRateLimitReserve = minRateLimitReserve;
        }
    }

    public static class Health {
        private boolean autoSnapshotEnabled = true;
        private long snapshotIntervalMs = 3600000L;
        private int snapshotPeriodHours = 24;

        public boolean isAutoSnapshotEnabled() {
            return autoSnapshotEnabled;
        }

        public void setAutoSnapshotEnabled(boolean autoSnapshotEnabled) {
            this.autoSnapshotEnabled = autoSnapshotEnabled;
        }

        public long getSnapshotIntervalMs() {
            return snapshotIntervalMs;
        }

        public void setSnapshotIntervalMs(long snapshotIntervalMs) {
            this.snapshotIntervalMs = snapshotIntervalMs;
        }

        public int getSnapshotPeriodHours() {
            return snapshotPeriodHours;
        }

        public void setSnapshotPeriodHours(int snapshotPeriodHours) {
            this.snapshotPeriodHours = snapshotPeriodHours;
        }
    }

    public static class SonarQube {
        private String url = "";
        private String token = "";
        private String organization = "";
        private boolean autoSyncEnabled = false;
        private long syncIntervalMs = 1800000L;
        private int connectTimeoutMs = 5000;
        private int readTimeoutMs = 15000;

        public String getUrl() {
            return url;
        }

        public void setUrl(String url) {
            this.url = url;
        }

        public String getToken() {
            return token;
        }

        public void setToken(String token) {
            this.token = token;
        }

        public String getOrganization() {
            return organization;
        }

        public void setOrganization(String organization) {
            this.organization = organization;
        }

        public boolean isAutoSyncEnabled() {
            return autoSyncEnabled;
        }

        public void setAutoSyncEnabled(boolean autoSyncEnabled) {
            this.autoSyncEnabled = autoSyncEnabled;
        }

        public long getSyncIntervalMs() {
            return syncIntervalMs;
        }

        public void setSyncIntervalMs(long syncIntervalMs) {
            this.syncIntervalMs = syncIntervalMs;
        }

        public int getConnectTimeoutMs() {
            return connectTimeoutMs;
        }

        public void setConnectTimeoutMs(int connectTimeoutMs) {
            this.connectTimeoutMs = connectTimeoutMs;
        }

        public int getReadTimeoutMs() {
            return readTimeoutMs;
        }

        public void setReadTimeoutMs(int readTimeoutMs) {
            this.readTimeoutMs = readTimeoutMs;
        }
    }

    public static class Workload {
        private int overloadThreshold = 5;
        private int underutilizedThreshold = 1;

        public int getOverloadThreshold() {
            return overloadThreshold;
        }

        public void setOverloadThreshold(int overloadThreshold) {
            this.overloadThreshold = overloadThreshold;
        }

        public int getUnderutilizedThreshold() {
            return underutilizedThreshold;
        }

        public void setUnderutilizedThreshold(int underutilizedThreshold) {
            this.underutilizedThreshold = underutilizedThreshold;
        }
    }

    public static class Notifications {
        private boolean overdueScanEnabled = true;
        private long overdueScanIntervalMs = 1800000L;

        public boolean isOverdueScanEnabled() {
            return overdueScanEnabled;
        }

        public void setOverdueScanEnabled(boolean overdueScanEnabled) {
            this.overdueScanEnabled = overdueScanEnabled;
        }

        public long getOverdueScanIntervalMs() {
            return overdueScanIntervalMs;
        }

        public void setOverdueScanIntervalMs(long overdueScanIntervalMs) {
            this.overdueScanIntervalMs = overdueScanIntervalMs;
        }
    }

    public static class Ai {
        private boolean enabled = true;
        private String provider = "openai-compatible";
        private String baseUrl = "https://api.openai.com/v1";
        private String apiKey = "";
        private String model = "gpt-4o-mini";
        private int connectTimeoutMs = 5000;
        private int readTimeoutMs = 25000;
        private int maxDiffChars = 32000;
        private int maxRequestsPerHour = 20;

        public boolean isEnabled() {
            return enabled;
        }

        public void setEnabled(boolean enabled) {
            this.enabled = enabled;
        }

        public String getProvider() {
            return provider;
        }

        public void setProvider(String provider) {
            this.provider = provider;
        }

        public String getBaseUrl() {
            return baseUrl;
        }

        public void setBaseUrl(String baseUrl) {
            this.baseUrl = baseUrl;
        }

        public String getApiKey() {
            return apiKey;
        }

        public void setApiKey(String apiKey) {
            this.apiKey = apiKey;
        }

        public String getModel() {
            return model;
        }

        public void setModel(String model) {
            this.model = model;
        }

        public int getConnectTimeoutMs() {
            return connectTimeoutMs;
        }

        public void setConnectTimeoutMs(int connectTimeoutMs) {
            this.connectTimeoutMs = connectTimeoutMs;
        }

        public int getReadTimeoutMs() {
            return readTimeoutMs;
        }

        public void setReadTimeoutMs(int readTimeoutMs) {
            this.readTimeoutMs = readTimeoutMs;
        }

        public int getMaxDiffChars() {
            return maxDiffChars;
        }

        public void setMaxDiffChars(int maxDiffChars) {
            this.maxDiffChars = maxDiffChars;
        }

        public int getMaxRequestsPerHour() {
            return maxRequestsPerHour;
        }

        public void setMaxRequestsPerHour(int maxRequestsPerHour) {
            this.maxRequestsPerHour = maxRequestsPerHour;
        }
    }

    public static class SecurityMonitoring {
        private int failedLoginAlertThreshold = 3;
        private long failedLoginWindowSeconds = 300L;
        private long alertDedupWindowSeconds = 900L;
        private int retentionDays = 90;

        public int getFailedLoginAlertThreshold() {
            return failedLoginAlertThreshold;
        }

        public void setFailedLoginAlertThreshold(int failedLoginAlertThreshold) {
            this.failedLoginAlertThreshold = failedLoginAlertThreshold;
        }

        public long getFailedLoginWindowSeconds() {
            return failedLoginWindowSeconds;
        }

        public void setFailedLoginWindowSeconds(long failedLoginWindowSeconds) {
            this.failedLoginWindowSeconds = failedLoginWindowSeconds;
        }

        public long getAlertDedupWindowSeconds() {
            return alertDedupWindowSeconds;
        }

        public void setAlertDedupWindowSeconds(long alertDedupWindowSeconds) {
            this.alertDedupWindowSeconds = alertDedupWindowSeconds;
        }

        public int getRetentionDays() {
            return retentionDays;
        }

        public void setRetentionDays(int retentionDays) {
            this.retentionDays = retentionDays;
        }
    }

    public static class Reports {
        private int maxRowsPerExport = 500;

        public int getMaxRowsPerExport() {
            return maxRowsPerExport;
        }

        public void setMaxRowsPerExport(int maxRowsPerExport) {
            this.maxRowsPerExport = maxRowsPerExport;
        }
    }

    public static class DemoSeed {
        private boolean enabled = false;
        private String defaultPassword = "";

        public boolean isEnabled() {
            return enabled;
        }

        public void setEnabled(boolean enabled) {
            this.enabled = enabled;
        }

        public String getDefaultPassword() {
            return defaultPassword;
        }

        public void setDefaultPassword(String defaultPassword) {
            this.defaultPassword = defaultPassword;
        }
    }
}
