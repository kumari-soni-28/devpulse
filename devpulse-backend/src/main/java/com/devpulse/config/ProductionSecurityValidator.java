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
        String jwtSecret = appProperties.getSecurity().getJwt().getSecret();
        if (!StringUtils.hasText(jwtSecret) || jwtSecret.contains("local-development-only") || jwtSecret.contains("change-me")) {
            throw new IllegalStateException("Production deployment blocked: insecure or missing JWT_SECRET");
        }
        byte[] decoded;
        try {
            decoded = Base64.getDecoder().decode(jwtSecret);
        } catch (IllegalArgumentException ex) {
            decoded = jwtSecret.getBytes(StandardCharsets.UTF_8);
        }
        if (decoded.length < 32) {
            throw new IllegalStateException("Production deployment blocked: JWT_SECRET must be >= 256 bits");
        }

        String dbPassword = environment.getProperty("spring.datasource.password");
        if (!StringUtils.hasText(dbPassword) || "postgres".equals(dbPassword)) {
            throw new IllegalStateException("Production deployment blocked: insecure or missing DB_PASSWORD");
        }
    }
}
