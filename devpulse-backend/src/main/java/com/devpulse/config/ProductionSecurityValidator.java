package com.devpulse.config;

import jakarta.annotation.PostConstruct;
import org.springframework.context.annotation.Profile;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.Base64;
import java.nio.charset.StandardCharsets;

/**
 * Fails fast on startup if the production profile is launched with insecure or missing secrets.
 */
@Component
@Profile("prod")
public class ProductionSecurityValidator {

    private final AppProperties appProperties;
    private final Environment environment;

    public ProductionSecurityValidator(AppProperties appProperties, Environment environment) {
        this.appProperties = appProperties;
        this.environment = environment;
    }

    @PostConstruct
    public void validateProductionConfiguration() {
        validateSecretKey(
            appProperties.getSecurity().getJwt().getSecret(),
            "JWT_SECRET"
        );
        validateSecretKey(
            appProperties.getGithub().getTokenEncryptionKey(),
            "GITHUB_TOKEN_ENCRYPTION_KEY"
        );

        String dbPassword = environment.getProperty("spring.datasource.password");
        if (!StringUtils.hasText(dbPassword)
                || "postgres".equals(dbPassword)
                || containsPlaceholder(dbPassword)) {
            throw new IllegalStateException("Production deployment blocked: insecure or missing DB_PASSWORD");
        }
    }

    private void validateSecretKey(String rawSecret, String envName) {
        if (!StringUtils.hasText(rawSecret) || containsPlaceholder(rawSecret)) {
            throw new IllegalStateException("Production deployment blocked: insecure or missing " + envName);
        }
        byte[] decoded;
        try {
            decoded = Base64.getDecoder().decode(rawSecret);
        } catch (IllegalArgumentException ex) {
            decoded = rawSecret.getBytes(StandardCharsets.UTF_8);
        }
        if (decoded.length < 32) {
            throw new IllegalStateException("Production deployment blocked: " + envName + " must be >= 256 bits");
        }
    }

    private boolean containsPlaceholder(String value) {
        String lower = value.toLowerCase();
        return lower.contains("local-development-only")
            || lower.contains("change-me")
            || lower.contains("change_me");
    }
}
