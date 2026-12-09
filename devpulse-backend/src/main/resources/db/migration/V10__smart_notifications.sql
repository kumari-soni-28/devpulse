-- =============================================================================
-- DevPulse Platform - Smart Notifications (V10)
-- =============================================================================

CREATE TABLE notifications (
    id          BIGSERIAL PRIMARY KEY,
    user_id     BIGINT        NOT NULL,
    project_id  BIGINT,
    type        VARCHAR(50)   NOT NULL,
    severity    VARCHAR(20)   NOT NULL DEFAULT 'INFO',
    title       VARCHAR(200)  NOT NULL,
    message     VARCHAR(1000) NOT NULL,
    entity_type VARCHAR(50),
    entity_id   BIGINT,
    action_url  VARCHAR(255),
    dedup_key   VARCHAR(200),
    is_read     BOOLEAN       NOT NULL DEFAULT FALSE,
    read_at     TIMESTAMP WITH TIME ZONE,
    dismissed   BOOLEAN       NOT NULL DEFAULT FALSE,
    created_at  TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at  TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_notifications_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE,
    CONSTRAINT fk_notifications_project FOREIGN KEY (project_id) REFERENCES projects (id) ON DELETE CASCADE
);

CREATE INDEX idx_notifications_user_active ON notifications (user_id, dismissed, is_read, created_at);
CREATE INDEX idx_notifications_project_id ON notifications (project_id);
CREATE INDEX idx_notifications_dedup ON notifications (user_id, dedup_key);
