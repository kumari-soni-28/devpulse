-- =============================================================================
-- DevPulse Platform - RBAC, Team Management & Audit Log Indexes (V8)
-- =============================================================================

CREATE INDEX IF NOT EXISTS idx_project_members_role ON project_members (project_role);
CREATE INDEX IF NOT EXISTS idx_activity_logs_entity_action_created ON activity_logs (entity_type, action, created_at);
CREATE INDEX IF NOT EXISTS idx_activity_logs_user_created ON activity_logs (user_id, created_at);
