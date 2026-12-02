-- =============================================================================
-- DevPulse Platform - Persist Safe Repository Sync Failure Reasons (V6)
-- =============================================================================

ALTER TABLE repositories ADD COLUMN sync_error VARCHAR(500);
