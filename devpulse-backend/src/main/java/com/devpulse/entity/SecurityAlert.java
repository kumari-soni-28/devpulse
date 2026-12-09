package com.devpulse.entity;

import com.devpulse.entity.enums.SecurityAlertStatus;
import com.devpulse.entity.enums.SecuritySeverity;
import jakarta.persistence.*;

import java.time.Instant;

@Entity
@Table(
    name = "security_alerts",
    indexes = {
        @Index(name = "idx_security_alerts_status_detected", columnList = "status, detected_at"),
        @Index(name = "idx_security_alerts_dedup", columnList = "dedup_key, status, detected_at")
    }
)
public class SecurityAlert extends BaseEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "alert_type", nullable = false, length = 50)
    private String alertType;

    @Enumerated(EnumType.STRING)
    @Column(name = "severity", nullable = false, length = 20)
    private SecuritySeverity severity = SecuritySeverity.HIGH;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private SecurityAlertStatus status = SecurityAlertStatus.OPEN;

    @Column(name = "source_ip", length = 64)
    private String sourceIp;

    @Column(name = "target_identifier", length = 150)
    private String targetIdentifier;

    @Column(name = "title", nullable = false, length = 250)
    private String title;

    @Column(name = "description", nullable = false, length = 1500)
    private String description;

    @Column(name = "evidence_json", length = 2000)
    private String evidenceJson;

    @Column(name = "attempt_count", nullable = false)
    private int attemptCount = 1;

    @Column(name = "dedup_key", nullable = false, length = 180)
    private String dedupKey;

    @Column(name = "detected_at", nullable = false)
    private Instant detectedAt = Instant.now();

    @Column(name = "acknowledged_by_id")
    private Long acknowledgedById;

    @Column(name = "acknowledged_at")
    private Instant acknowledgedAt;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getAlertType() { return alertType; }
    public void setAlertType(String alertType) { this.alertType = alertType; }
    public SecuritySeverity getSeverity() { return severity; }
    public void setSeverity(SecuritySeverity severity) { this.severity = severity; }
    public SecurityAlertStatus getStatus() { return status; }
    public void setStatus(SecurityAlertStatus status) { this.status = status; }
    public String getSourceIp() { return sourceIp; }
    public void setSourceIp(String sourceIp) { this.sourceIp = sourceIp; }
    public String getTargetIdentifier() { return targetIdentifier; }
    public void setTargetIdentifier(String targetIdentifier) { this.targetIdentifier = targetIdentifier; }
    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }
    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }
    public String getEvidenceJson() { return evidenceJson; }
    public void setEvidenceJson(String evidenceJson) { this.evidenceJson = evidenceJson; }
    public int getAttemptCount() { return attemptCount; }
    public void setAttemptCount(int attemptCount) { this.attemptCount = attemptCount; }
    public String getDedupKey() { return dedupKey; }
    public void setDedupKey(String dedupKey) { this.dedupKey = dedupKey; }
    public Instant getDetectedAt() { return detectedAt; }
    public void setDetectedAt(Instant detectedAt) { this.detectedAt = detectedAt; }
    public Long getAcknowledgedById() { return acknowledgedById; }
    public void setAcknowledgedById(Long acknowledgedById) { this.acknowledgedById = acknowledgedById; }
    public Instant getAcknowledgedAt() { return acknowledgedAt; }
    public void setAcknowledgedAt(Instant acknowledgedAt) { this.acknowledgedAt = acknowledgedAt; }
}
