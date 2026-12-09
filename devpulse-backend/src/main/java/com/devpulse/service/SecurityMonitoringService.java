package com.devpulse.service;

import com.devpulse.config.AppProperties;
import com.devpulse.dto.response.*;
import com.devpulse.entity.SecurityAlert;
import com.devpulse.entity.SecurityEvent;
import com.devpulse.entity.enums.SecurityAlertStatus;
import com.devpulse.entity.enums.SecurityEventType;
import com.devpulse.entity.enums.SecuritySeverity;
import com.devpulse.exception.ResourceNotFoundException;
import com.devpulse.integration.ai.SecretRedactor;
import com.devpulse.repository.SecurityAlertRepository;
import com.devpulse.repository.SecurityEventRepository;
import com.devpulse.security.SecurityUtils;
import jakarta.persistence.criteria.Predicate;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.StringUtils;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.*;

@Service
public class SecurityMonitoringService {

    private static final Logger log = LoggerFactory.getLogger(SecurityMonitoringService.class);

    private static final List<SecurityEventType> ADMIN_AND_CONFIG_TYPES = List.of(
        SecurityEventType.ROLE_CHANGED,
        SecurityEventType.USER_STATUS_CHANGED,
        SecurityEventType.ADMIN_ACTION,
        SecurityEventType.CONFIG_CHANGED
    );

    private final SecurityEventRepository eventRepository;
    private final SecurityAlertRepository alertRepository;
    private final AppProperties appProperties;
    private final SecretRedactor secretRedactor;
    private final TransactionTemplate requiresNewTx;

    public SecurityMonitoringService(
            SecurityEventRepository eventRepository,
            SecurityAlertRepository alertRepository,
            AppProperties appProperties,
            SecretRedactor secretRedactor
    ) {
        this(eventRepository, alertRepository, appProperties, secretRedactor, null);
    }

    @Autowired
    public SecurityMonitoringService(
            SecurityEventRepository eventRepository,
            SecurityAlertRepository alertRepository,
            AppProperties appProperties,
            SecretRedactor secretRedactor,
            PlatformTransactionManager transactionManager
    ) {
        this.eventRepository = eventRepository;
        this.alertRepository = alertRepository;
        this.appProperties = appProperties;
        this.secretRedactor = secretRedactor;
        if (transactionManager != null) {
            TransactionTemplate tpl = new TransactionTemplate(transactionManager);
            tpl.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
            this.requiresNewTx = tpl;
        } else {
            this.requiresNewTx = null;
        }
    }

    public void recordLoginSuccess(Long userId, String username, String sourceIp) {
        saveSafely(() -> {
            SecurityEvent ev = SecurityEvent.create(
                SecurityEventType.LOGIN_SUCCESS,
                SecuritySeverity.INFO,
                userId,
                safeShort(username, 110),
                normalizeIp(sourceIp),
                "/api/v1/auth/login",
                "SUCCESS",
                "Successful login for @" + safeShort(username, 80),
                null,
                Instant.now()
            );
            eventRepository.save(ev);
        }, "LOGIN_SUCCESS");
    }

    public void recordLoginFailure(String attemptedIdentifier, String sourceIp, String reason) {
        saveSafely(() -> {
            String safeIp = normalizeIp(sourceIp);
            String safeTarget = sanitizeIdentifier(attemptedIdentifier);
            Instant now = Instant.now();

            SecurityEvent ev = SecurityEvent.create(
                SecurityEventType.LOGIN_FAILURE,
                SecuritySeverity.MEDIUM,
                null,
                safeTarget,
                safeIp,
                "/api/v1/auth/login",
                "FAILURE",
                "Failed login attempt for identifier '" + safeTarget + "' from " + safeIp,
                "{\"reason\":\"" + safeJsonValue(reason) + "\"}",
                now
            );
            eventRepository.save(ev);
            evaluateFailedLoginBurst(safeIp, safeTarget, now);
        }, "LOGIN_FAILURE");
    }

    public void recordLoginRateLimited(String attemptedIdentifier, String sourceIp) {
        saveSafely(() -> {
            String safeIp = normalizeIp(sourceIp);
            String safeTarget = sanitizeIdentifier(attemptedIdentifier);
            Instant now = Instant.now();

            SecurityEvent ev = SecurityEvent.create(
                SecurityEventType.LOGIN_RATE_LIMITED,
                SecuritySeverity.HIGH,
                null,
                safeTarget,
                safeIp,
                "/api/v1/auth/login",
                "BLOCKED",
                "Login rate limit triggered for '" + safeTarget + "' from " + safeIp,
                null,
                now
            );
            eventRepository.save(ev);
            upsertDeduplicatedAlert(
                "RATE_LIMIT_TRIGGERED",
                "RATE_LIMIT:" + safeIp,
                SecuritySeverity.HIGH,
                safeIp,
                safeTarget,
                "Login brute-force rate limit triggered from " + safeIp,
                "Sliding-window authentication rate limit blocked excessive attempts for identifier '" + safeTarget + "'. Account remains unlocked.",
                now,
                appProperties.getSecurity().getLoginRateLimit().getMaxAttempts()
            );
        }, "LOGIN_RATE_LIMITED");
    }

    public void recordLogout(Long userId, String username, String sourceIp) {
        saveSafely(() -> {
            SecurityEvent ev = SecurityEvent.create(
                SecurityEventType.LOGOUT,
                SecuritySeverity.INFO,
                userId,
                safeShort(username, 110),
                normalizeIp(sourceIp),
                "/api/v1/auth/logout",
                "SUCCESS",
                "User session ended via logout for @" + safeShort(username, 80),
                null,
                Instant.now()
            );
            eventRepository.save(ev);
        }, "LOGOUT");
    }

    public void recordUnauthorizedAccess(
            Long actorUserId,
            String actorUsername,
            String sourceIp,
            String method,
            String path,
            String reason
    ) {
        saveSafely(() -> {
            String safeIp = normalizeIp(sourceIp);
            String safePath = safeShort(path, 180);
            SecurityEvent ev = SecurityEvent.create(
                SecurityEventType.UNAUTHORIZED_ACCESS,
                SecuritySeverity.MEDIUM,
                actorUserId,
                safeShort(actorUsername, 110),
                safeIp,
                safePath,
                "DENIED",
                "Blocked " + safeShort(method, 10) + " " + safePath + ": insufficient permissions",
                "{\"method\":\"" + safeJsonValue(method) + "\",\"reason\":\"" + safeJsonValue(reason) + "\"}",
                Instant.now()
            );
            eventRepository.save(ev);
        }, "UNAUTHORIZED_ACCESS");
    }

    public void recordAdminOrConfigEvent(
            SecurityEventType type,
            SecuritySeverity severity,
            Long actorUserId,
            String actorUsername,
            String targetResource,
            String summary,
            String metadataJson
    ) {
        saveSafely(() -> {
            String redactedMeta = StringUtils.hasText(metadataJson)
                ? safeShort(secretRedactor.redact(metadataJson).sanitizedText(), 1900)
                : null;
            String redactedSummary = safeShort(secretRedactor.redact(summary).sanitizedText(), 480);
            SecurityEvent ev = SecurityEvent.create(
                type,
                severity,
                actorUserId,
                safeShort(actorUsername, 110),
                null,
                safeShort(targetResource, 190),
                "SUCCESS",
                redactedSummary,
                redactedMeta,
                Instant.now()
            );
            eventRepository.save(ev);
        }, type.name());
    }

    @Transactional(readOnly = true)
    public SecurityOverviewResponse getOverview(int days) {
        int safeDays = Math.min(Math.max(days, 1), 60);
        Instant now = Instant.now();
        Instant last24h = now.minus(24, ChronoUnit.HOURS);
        Instant last7d = now.minus(7, ChronoUnit.DAYS);

        long total24h = eventRepository.countByOccurredAtAfter(last24h);
        long failed24h = eventRepository.countByEventTypeAndOccurredAtAfter(SecurityEventType.LOGIN_FAILURE, last24h);
        long success24h = eventRepository.countByEventTypeAndOccurredAtAfter(SecurityEventType.LOGIN_SUCCESS, last24h);
        long openAlerts = alertRepository.countByStatus(SecurityAlertStatus.OPEN);
        long highSeverity24h = eventRepository.countBySeverityInAndOccurredAtAfter(
            List.of(SecuritySeverity.HIGH, SecuritySeverity.CRITICAL), last24h
        );
        long adminConfig7d = eventRepository.countByEventTypeInAndOccurredAtAfter(ADMIN_AND_CONFIG_TYPES, last7d);

        LocalDate today = LocalDate.now(ZoneOffset.UTC);
        LocalDate startDate = today.minusDays(safeDays - 1L);
        Instant cutoff = startDate.atStartOfDay(ZoneOffset.UTC).toInstant();

        Map<LocalDate, long[]> buckets = new LinkedHashMap<>();
        for (int i = 0; i < safeDays; i++) {
            buckets.put(startDate.plusDays(i), new long[4]);
        }

        List<Object[]> points = eventRepository.findTrendPointsSince(cutoff);
        for (Object[] row : points) {
            Instant ts = (Instant) row[0];
            SecurityEventType type = (SecurityEventType) row[1];
            LocalDate day = ts.atZone(ZoneOffset.UTC).toLocalDate();
            long[] counts = buckets.get(day);
            if (counts == null) continue;
            if (type == SecurityEventType.LOGIN_SUCCESS) counts[0]++;
            else if (type == SecurityEventType.LOGIN_FAILURE) counts[1]++;
            else if (type == SecurityEventType.SUSPICIOUS_ACTIVITY || type == SecurityEventType.LOGIN_RATE_LIMITED || type == SecurityEventType.UNAUTHORIZED_ACCESS) counts[2]++;
            else if (ADMIN_AND_CONFIG_TYPES.contains(type)) counts[3]++;
        }

        List<SecurityOverviewResponse.DailySecurityTrendPoint> trend = buckets.entrySet().stream()
            .map(e -> new SecurityOverviewResponse.DailySecurityTrendPoint(
                e.getKey().toString(), e.getValue()[0], e.getValue()[1], e.getValue()[2], e.getValue()[3]
            ))
            .toList();

        List<SecurityAlertResponse> openAlertList = alertRepository.findTop10ByStatusOrderByDetectedAtDesc(SecurityAlertStatus.OPEN)
            .stream()
            .map(this::toAlertResponse)
            .toList();

        return new SecurityOverviewResponse(
            total24h,
            failed24h,
            success24h,
            openAlerts,
            highSeverity24h,
            adminConfig7d,
            appProperties.getSecurityMonitoring().getFailedLoginAlertThreshold(),
            appProperties.getSecurityMonitoring().getFailedLoginWindowSeconds(),
            appProperties.getSecurityMonitoring().getRetentionDays(),
            trend,
            openAlertList
        );
    }

    @Transactional(readOnly = true)
    public PagedResponse<SecurityEventResponse> searchEvents(
            SecurityEventType eventType,
            SecuritySeverity severity,
            LocalDate startDate,
            LocalDate endDate,
            String search,
            Pageable pageable
    ) {
        Specification<SecurityEvent> spec = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (eventType != null) {
                predicates.add(cb.equal(root.get("eventType"), eventType));
            }
            if (severity != null) {
                predicates.add(cb.equal(root.get("severity"), severity));
            }
            if (startDate != null) {
                predicates.add(cb.greaterThanOrEqualTo(root.get("occurredAt"),
                    startDate.atStartOfDay(ZoneOffset.UTC).toInstant()));
            }
            if (endDate != null) {
                predicates.add(cb.lessThanOrEqualTo(root.get("occurredAt"),
                    endDate.plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant().minusMillis(1)));
            }
            if (StringUtils.hasText(search)) {
                String pattern = "%" + search.trim().toLowerCase(Locale.ROOT) + "%";
                predicates.add(cb.or(
                    cb.like(cb.lower(root.get("summary")), pattern),
                    cb.like(cb.lower(root.get("actorUsername")), pattern),
                    cb.like(cb.lower(root.get("sourceIp")), pattern),
                    cb.like(cb.lower(root.get("targetResource")), pattern)
                ));
            }
            return cb.and(predicates.toArray(Predicate[]::new));
        };

        Page<SecurityEvent> page = eventRepository.findAll(spec, pageable);
        return PagedResponse.from(page, this::toEventResponse);
    }

    @Transactional(readOnly = true)
    public SecurityEventResponse getEventById(Long id) {
        SecurityEvent ev = eventRepository.findById(id)
            .orElseThrow(() -> new ResourceNotFoundException("Security event not found with id: " + id));
        return toEventResponse(ev);
    }

    @Transactional(readOnly = true)
    public PagedResponse<SecurityAlertResponse> getAlerts(SecurityAlertStatus status, Pageable pageable) {
        Page<SecurityAlert> page = status != null
            ? alertRepository.findByStatusOrderByDetectedAtDesc(status, pageable)
            : alertRepository.findAllByOrderByDetectedAtDesc(pageable);
        return PagedResponse.from(page, this::toAlertResponse);
    }

    @Transactional
    public SecurityAlertResponse updateAlertStatus(Long alertId, SecurityAlertStatus newStatus) {
        SecurityAlert alert = alertRepository.findById(alertId)
            .orElseThrow(() -> new ResourceNotFoundException("Security alert not found with id: " + alertId));

        Long actorId = SecurityUtils.getCurrentUserId();
        String actorUsername = SecurityUtils.getCurrentUsername();

        alert.setStatus(newStatus);
        alert.setAcknowledgedById(actorId);
        alert.setAcknowledgedAt(Instant.now());
        SecurityAlert saved = alertRepository.save(alert);

        recordAdminOrConfigEvent(
            SecurityEventType.ADMIN_ACTION,
            SecuritySeverity.INFO,
            actorId,
            actorUsername,
            "security-alert:" + saved.getId(),
            "Updated security alert #" + saved.getId() + " status to " + newStatus.name(),
            "{\"alertId\":" + saved.getId() + ",\"status\":\"" + newStatus.name() + "\"}"
        );
        return toAlertResponse(saved);
    }

    @Scheduled(cron = "0 15 3 * * *")
    @Transactional
    public int applyRetentionPolicy() {
        int retentionDays = Math.max(7, appProperties.getSecurityMonitoring().getRetentionDays());
        Instant cutoff = Instant.now().minus(retentionDays, ChronoUnit.DAYS);
        int deleted = eventRepository.purgeOlderThan(cutoff);
        if (deleted > 0) {
            log.info("Security audit retention purge removed {} events older than {} days", deleted, retentionDays);
        }
        return deleted;
    }

    private void evaluateFailedLoginBurst(String sourceIp, String targetIdentifier, Instant now) {
        int threshold = Math.max(2, appProperties.getSecurityMonitoring().getFailedLoginAlertThreshold());
        long windowSeconds = Math.max(30, appProperties.getSecurityMonitoring().getFailedLoginWindowSeconds());
        Instant windowStart = now.minusSeconds(windowSeconds);

        long failureCount = eventRepository.countByEventTypeAndSourceIpAndOccurredAtAfter(
            SecurityEventType.LOGIN_FAILURE, sourceIp, windowStart
        );
        if (failureCount < threshold) {
            return;
        }

        SecuritySeverity alertSeverity = failureCount >= threshold * 2L ? SecuritySeverity.CRITICAL : SecuritySeverity.HIGH;
        String dedupKey = "FAILED_LOGIN_BURST:" + sourceIp;
        boolean createdNew = upsertDeduplicatedAlert(
            "REPEATED_FAILED_LOGINS",
            dedupKey,
            alertSeverity,
            sourceIp,
            targetIdentifier,
            "Repeated failed login attempts detected from " + sourceIp,
            "Detected " + failureCount + " failed login attempts from IP " + sourceIp
                + " within " + windowSeconds + "s (threshold=" + threshold + "). Account remains active for admin review.",
            now,
            (int) failureCount
        );

        if (createdNew) {
            SecurityEvent suspicious = SecurityEvent.create(
                SecurityEventType.SUSPICIOUS_ACTIVITY,
                alertSeverity,
                null,
                targetIdentifier,
                sourceIp,
                "/api/v1/auth/login",
                "ALERT_RAISED",
                "Suspicious login burst: " + failureCount + " failed attempts from " + sourceIp + " in " + windowSeconds + "s",
                "{\"attemptCount\":" + failureCount + ",\"windowSeconds\":" + windowSeconds + ",\"threshold\":" + threshold + "}",
                now
            );
            eventRepository.save(suspicious);
        }
    }

    private boolean upsertDeduplicatedAlert(
            String alertType,
            String dedupKey,
            SecuritySeverity severity,
            String sourceIp,
            String targetIdentifier,
            String title,
            String description,
            Instant now,
            int attemptCount
    ) {
        long dedupSeconds = Math.max(60, appProperties.getSecurityMonitoring().getAlertDedupWindowSeconds());
        Instant dedupCutoff = now.minusSeconds(dedupSeconds);

        Optional<SecurityAlert> existingOpt = alertRepository
            .findFirstByDedupKeyAndStatusInAndDetectedAtAfterOrderByDetectedAtDesc(
                dedupKey,
                List.of(SecurityAlertStatus.OPEN, SecurityAlertStatus.ACKNOWLEDGED),
                dedupCutoff
            );

        String evidence = "{\"sourceIp\":\"" + safeJsonValue(sourceIp) + "\",\"target\":\""
            + safeJsonValue(targetIdentifier) + "\",\"attemptCount\":" + attemptCount
            + ",\"lastSeenAt\":\"" + now + "\"}";

        if (existingOpt.isPresent()) {
            SecurityAlert existing = existingOpt.get();
            existing.setAttemptCount(Math.max(existing.getAttemptCount() + 1, attemptCount));
            existing.setSeverity(severity.ordinal() > existing.getSeverity().ordinal() ? severity : existing.getSeverity());
            existing.setEvidenceJson(evidence);
            existing.setDetectedAt(now);
            alertRepository.save(existing);
            return false;
        }

        SecurityAlert alert = new SecurityAlert();
        alert.setAlertType(alertType);
        alert.setSeverity(severity);
        alert.setStatus(SecurityAlertStatus.OPEN);
        alert.setSourceIp(sourceIp);
        alert.setTargetIdentifier(safeShort(targetIdentifier, 140));
        alert.setTitle(safeShort(title, 240));
        alert.setDescription(safeShort(description, 1450));
        alert.setEvidenceJson(evidence);
        alert.setAttemptCount(attemptCount);
        alert.setDedupKey(safeShort(dedupKey, 175));
        alert.setDetectedAt(now);
        alertRepository.save(alert);
        return true;
    }

    private void saveSafely(Runnable action, String eventLabel) {
        try {
            if (requiresNewTx != null) {
                requiresNewTx.executeWithoutResult(status -> action.run());
            } else {
                action.run();
            }
        } catch (RuntimeException ex) {
            // Never swallow silently: surface failure in server logs without crashing caller transaction
            log.error("Security audit logging failure for [{}]: {}", eventLabel, ex.getMessage(), ex);
        }
    }

    private SecurityEventResponse toEventResponse(SecurityEvent e) {
        return new SecurityEventResponse(
            e.getId(),
            e.getEventType(),
            e.getSeverity(),
            e.getActorUserId(),
            e.getActorUsername(),
            e.getSourceIp(),
            e.getTargetResource(),
            e.getOutcome(),
            e.getSummary(),
            e.getMetadataJson(),
            e.getOccurredAt()
        );
    }

    private SecurityAlertResponse toAlertResponse(SecurityAlert a) {
        return new SecurityAlertResponse(
            a.getId(),
            a.getAlertType(),
            a.getSeverity(),
            a.getStatus(),
            a.getSourceIp(),
            a.getTargetIdentifier(),
            a.getTitle(),
            a.getDescription(),
            a.getEvidenceJson(),
            a.getAttemptCount(),
            a.getDetectedAt(),
            a.getAcknowledgedById(),
            a.getAcknowledgedAt()
        );
    }

    private String normalizeIp(String raw) {
        return StringUtils.hasText(raw) ? safeShort(raw.trim(), 60) : "unknown";
    }

    private String sanitizeIdentifier(String raw) {
        if (!StringUtils.hasText(raw)) return "unknown";
        String redacted = secretRedactor.redact(raw.trim()).sanitizedText();
        return safeShort(redacted.replaceAll("[\\r\\n\\t]+", " "), 110);
    }

    private String safeJsonValue(String raw) {
        if (raw == null) return "";
        return safeShort(raw.replace("\\", "").replace("\"", "'").replaceAll("[\\r\\n\\t]+", " "), 300);
    }

    private String safeShort(String value, int maxLen) {
        if (value == null) return null;
        String clean = value.replaceAll("[\\r\\n\\t]+", " ").trim();
        return clean.length() <= maxLen ? clean : clean.substring(0, maxLen);
    }
}
