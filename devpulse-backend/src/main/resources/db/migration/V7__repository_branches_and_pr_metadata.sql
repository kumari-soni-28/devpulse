-- =============================================================================
-- DevPulse Platform - Repository Branches & GitHub PR Timestamp (V7)
-- =============================================================================

ALTER TABLE repositories ADD COLUMN branches_count INTEGER NOT NULL DEFAULT 0;
ALTER TABLE repositories ADD COLUMN branches_summary VARCHAR(1000);

ALTER TABLE pull_requests ADD COLUMN github_created_at TIMESTAMP WITH TIME ZONE;
