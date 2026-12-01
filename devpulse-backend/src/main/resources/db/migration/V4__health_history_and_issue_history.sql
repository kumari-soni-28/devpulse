-- =============================================================================
-- DevPulse Platform - Project Health History & Issue Transition History (V4)
-- =============================================================================

CREATE TABLE project_health_snapshots (
    id                      BIGSERIAL PRIMARY KEY,
    project_id              BIGINT       NOT NULL,
    score                   INTEGER      NOT NULL,
    health_status           VARCHAR(30)  NOT NULL,
    issue_resolution_score  DOUBLE PRECISION,
    pr_activity_score       DOUBLE PRECISION,
    stale_issue_score       DOUBLE PRECISION,
    repo_activity_score     DOUBLE PRECISION,
    task_completion_score   DOUBLE PRECISION,
    overdue_task_score      DOUBLE PRECISION,
    explanation             VARCHAR(2000) NOT NULL,
    recorded_at             TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    created_at              TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at              TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_health_snapshots_project FOREIGN KEY (project_id) REFERENCES projects (id) ON DELETE CASCADE
);

CREATE INDEX idx_health_snapshots_project_recorded ON project_health_snapshots (project_id, recorded_at);

CREATE TABLE issue_histories (
    id            BIGSERIAL PRIMARY KEY,
    issue_id      BIGINT       NOT NULL,
    changed_by_id BIGINT,
    event_type    VARCHAR(40)  NOT NULL,
    field_name    VARCHAR(50)  NOT NULL,
    from_value    VARCHAR(255),
    to_value      VARCHAR(255),
    notes         VARCHAR(2000),
    created_at    TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at    TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_issue_histories_issue FOREIGN KEY (issue_id) REFERENCES issues (id) ON DELETE CASCADE,
    CONSTRAINT fk_issue_histories_user FOREIGN KEY (changed_by_id) REFERENCES users (id) ON DELETE SET NULL
);

CREATE INDEX idx_issue_histories_issue_created ON issue_histories (issue_id, created_at);
