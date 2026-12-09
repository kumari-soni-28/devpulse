package com.devpulse.entity;

import com.devpulse.entity.enums.SecurityEventType;
import com.devpulse.entity.enums.SecuritySeverity;
import jakarta.persistence.*;
import org.hibernate.annotations.Immutable;

import java.time.Instant;

/**
 * Append-only, immutable security audit event persisted in PostgreSQL.
 */
@Entity
@Immutable
@Table(
    name = "security_events",
    indexes = {
        @Index(name = "idx_security_events_type_occurred", columnList = "event_type, occurred_at"),
        @Index(name = "idx_security_events_severity_occurred", columnList = "severity, occurred_at"),
        @Index(name = "idx_security_events_ip_type_occurred", columnList = "source_ip, event_type, occurred_at"),
        @Index(name = "idx_security_events_actor", columnList = "actor_user_id, occurred_at")
    }
)
public class SecurityEvent {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Enumerated(EnumType.STRING)
    @Column(name = "event_type", nullable = false, updatable = false, length = 50)
    private SecurityEventType eventType;

    @Enumerated(EnumType.STRING)
    @Column(name = "severity", nullable = false, updatable = false, length = 20)
    private SecuritySeverity severity = SecuritySeverity.INFO;

    @Column(name = "actor_user_id", updatable = false)
    private Long actorUserId;

    @Column(name = "actor_username", updatable = false, length = 120)
    private String actorUsername;

    @Column(name = "source_ip", updatable = false, length = 64)
    private String sourceIp;

    @Column(name = "target_resource", updatable = false, length = 200)
    private String targetResource;

    @Column(name = "outcome", nullable = false, updatable = false, length = 30)
    private String outcome;

    @Column(name = "summary", nullable = false, updatable = false, length = 500)
    private String summary;

    @Column(name = "metadata_json", updatable = false, length = 2000)
    private String metadataJson;

    @Column(name = "occurred_at", nullable = false, updatable = false)
    private Instant occurredAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected SecurityEvent() {
    }

    public static SecurityEvent create(
            SecurityEventType eventType,
            SecuritySeverity severity,
            Long actorUserId,
            String actorUsername,
            String sourceIp,
            String targetResource,
            String outcome,
            String summary,
            String metadataJson,
            Instant occurredAt
    ) {
        SecurityEvent ev = new SecurityEvent();
        ev.eventType = eventType;
        ev.severity = severity != null ? severity : SecuritySeverity.INFO;
        ev.actorUserId = actorUserId;
        ev.actorUsername = actorUsername;
        ev.sourceIp = sourceIp;
        ev.targetResource = targetResource;
        ev.outcome = outcome;
        ev.summary = summary;
        ev.metadataJson = metadataJson;
        Instant ts = occurredAt != null ? occurredAt : Instant.now();
        ev.occurredAt = ts;
        ev.createdAt = ts;
        return ev;
    }

    public Long getId() { return id; }
    public SecurityEventType getEventType() { return eventType; }
    public SecuritySeverity getSeverity() { return severity; }
    public Long getActorUserId() { return actorUserId; }
    public String getActorUsername() { return actorUsername; }
    public String getSourceIp() { return sourceIp; }
    public String getTargetResource() { return targetResource; }
    public String getOutcome() { return outcome; }
    public String getSummary() { return summary; }
    public String getMetadataJson() { return metadataJson; }
    public Instant getOccurredAt() { return occurredAt; }
    public Instant getCreatedAt() { return createdAt; }
}
