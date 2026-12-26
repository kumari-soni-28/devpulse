-- =============================================================================
-- DevPulse Platform - Incremental Sync Cursors, Distributed Lock & Quota (V14)
-- =============================================================================

ALTER TABLE repositories ADD COLUMN sync_progress VARCHAR(120);
ALTER TABLE repositories ADD COLUMN sync_locked_until TIMESTAMP WITH TIME ZONE;
ALTER TABLE repositories ADD COLUMN next_retry_at TIMESTAMP WITH TIME ZONE;
ALTER TABLE repositories ADD COLUMN rate_limit_remaining INTEGER;
ALTER TABLE repositories ADD COLUMN rate_limit_limit INTEGER;
ALTER TABLE repositories ADD COLUMN rate_limit_reset_at TIMESTAMP WITH TIME ZONE;
ALTER TABLE repositories ADD COLUMN last_commit_synced_at TIMESTAMP WITH TIME ZONE;
ALTER TABLE repositories ADD COLUMN last_pr_synced_at TIMESTAMP WITH TIME ZONE;
ALTER TABLE repositories ADD COLUMN last_issue_synced_at TIMESTAMP WITH TIME ZONE;

CREATE INDEX idx_repositories_next_retry ON repositories(next_retry_at);
CREATE INDEX idx_repositories_sync_lock ON repositories(sync_locked_until);

CREATE TABLE github_rate_limit_states (
    id BIGSERIAL PRIMARY KEY,
    scope_key VARCHAR(100) NOT NULL,
    rate_limit_limit INTEGER,
    rate_limit_remaining INTEGER,
    rate_limit_reset_at TIMESTAMP WITH TIME ZONE,
    blocked_until TIMESTAMP WITH TIME ZONE,
    last_error_reason VARCHAR(400),
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    CONSTRAINT uk_github_rate_limit_scope UNIQUE (scope_key)
);
