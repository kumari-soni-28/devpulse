package com.devpulse.integration.ai;

import org.springframework.stereotype.Component;

import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Redacts detected credentials, tokens, private keys, and sensitive assignments
 * before repository code or pull request diffs are transmitted to external AI providers.
 */
@Component
public class SecretRedactor {

    private static final String REPLACEMENT = "[REDACTED_SECRET]";

    private static final List<Pattern> SECRET_PATTERNS = List.of(
        Pattern.compile("-----BEGIN [A-Z0-9 ]*PRIVATE KEY-----[\\s\\S]*?-----END [A-Z0-9 ]*PRIVATE KEY-----"),
        Pattern.compile("\\b(ghp|gho|ghu|ghs|ghr)_[A-Za-z0-9_]{20,}\\b"),
        Pattern.compile("\\bgithub_pat_[A-Za-z0-9_]{20,}\\b"),
        Pattern.compile("\\bsk-(?:proj-)?[A-Za-z0-9_-]{20,}\\b"),
        Pattern.compile("\\bAIza[0-9A-Za-z_-]{35}\\b"),
        Pattern.compile("\\bAKIA[0-9A-Z]{16}\\b"),
        Pattern.compile("(?i)\\bBearer\\s+[A-Za-z0-9._~+/=-]{16,}\\b"),
        Pattern.compile("\\beyJ[A-Za-z0-9_-]{10,}\\.[A-Za-z0-9_-]{10,}\\.[A-Za-z0-9_-]{10,}\\b"),
        Pattern.compile("(?i)([a-z][a-z0-9+.-]*://[^\\s:/@\"']+:)[^\\s@\"']+(@[^\\s\"']+)"),
        Pattern.compile("(?im)^([+-]?\\s*(?:[A-Z0-9_]*(?:PASSWORD|SECRET|TOKEN|API_KEY|PRIVATE_KEY|ACCESS_KEY|CREDENTIAL)[A-Z0-9_]*)\\s*[:=]\\s*)([\"']?)([^\\r\\n\"'#,;]{6,})\\2")
    );

    public RedactionResult redact(String input) {
        if (input == null || input.isEmpty()) {
            return new RedactionResult("", 0);
        }
        String current = input;
        int totalRedactions = 0;

        for (int idx = 0; idx < SECRET_PATTERNS.size(); idx++) {
            Pattern pattern = SECRET_PATTERNS.get(idx);
            Matcher matcher = pattern.matcher(current);
            StringBuilder sb = new StringBuilder();
            while (matcher.find()) {
                totalRedactions++;
                if (idx == 8) {
                    // URI with embedded password: keep scheme+user: and @host
                    matcher.appendReplacement(sb, Matcher.quoteReplacement(matcher.group(1) + REPLACEMENT + matcher.group(2)));
                } else if (idx == 9) {
                    // Key=value secret assignment: keep key = quote and mask secret value
                    matcher.appendReplacement(sb, Matcher.quoteReplacement(matcher.group(1) + matcher.group(2) + REPLACEMENT + matcher.group(2)));
                } else {
                    matcher.appendReplacement(sb, Matcher.quoteReplacement(REPLACEMENT));
                }
            }
            matcher.appendTail(sb);
            current = sb.toString();
        }
        return new RedactionResult(current, totalRedactions);
    }

    public record RedactionResult(String sanitizedText, int redactionCount) {}
}
