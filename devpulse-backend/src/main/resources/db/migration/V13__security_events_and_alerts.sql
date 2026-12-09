-- =============================================================================
-- DevPulse Platform - Advanced Security Monitoring & Alerts (V13)
-- =============================================================================

CREATE TABLE security_events (
    id                 BIGSERIAL PRIMARY KEY,
    event_type         VARCHAR(50)   NOT NULL,
    severity           VARCHAR(20)   NOT NULL DEFAULT 'INFO',
    actor_user_id      BIGINT,
    actor_username     VARCHAR(120),
    source_ip          VARCHAR(64),
    target_resource    VARCHAR(200),
    outcome            VARCHAR(30)   NOT NULL,
    summary            VARCHAR(500)  NOT NULL,
    metadata_json      VARCHAR(2000),
    occurred_at        TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    created_at         TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_security_events_actor FOREIGN KEY (actor_user_id) REFERENCES users (id) ON DELETE SET NULL
);

CREATE INDEX idx_security_events_type_occurred ON security_events (event_type, occurred_at);
CREATE INDEX idx_security_events_severity_occurred ON security_events (severity, occurred_at);
CREATE INDEX idx_security_events_ip_type_occurred ON security_events (source_ip, event_type, occurred_at);
CREATE INDEX idx_security_events_actor ON security_events (actor_user_id, occurred_at);

CREATE TABLE security_alerts (
    id                 BIGSERIAL PRIMARY KEY,
    alert_type         VARCHAR(50)   NOT NULL,
    severity           VARCHAR(20)   NOT NULL,
    status             VARCHAR(20)   NOT NULL DEFAULT 'OPEN',
    source_ip          VARCHAR(64),
    target_identifier  VARCHAR(150),
    title              VARCHAR(250)  NOT NULL,
    description        VARCHAR(1500) NOT NULL,
    evidence_json      VARCHAR(2000),
    attempt_count      INTEGER       NOT NULL DEFAULT 1,
    dedup_key          VARCHAR(180)  NOT NULL,
    detected_at        TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    acknowledged_by_id BIGINT,
    acknowledged_at    TIMESTAMP WITH TIME ZONE,
    created_at         TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at         TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_security_alerts_ack_user FOREIGN KEY (acknowledged_by_id) REFERENCES users (id) ON DELETE SET NULL
);

CREATE INDEX idx_security_alerts_status_detected ON security_alerts (status, detected_at);
CREATE INDEX idx_security_alerts_dedup ON security_alerts (dedup_key, status, detected_at);
