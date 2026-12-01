-- =============================================================================
-- DevPulse Platform - Persistent OAuth States & Analytics Indexes (V5)
-- =============================================================================

CREATE TABLE github_oauth_states (
    id          BIGSERIAL PRIMARY KEY,
    state_token VARCHAR(100) NOT NULL,
    user_id     BIGINT       NOT NULL,
    expires_at  TIMESTAMP WITH TIME ZONE NOT NULL,
    used        BOOLEAN      NOT NULL DEFAULT FALSE,
    created_at  TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at  TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uk_github_oauth_states_token UNIQUE (state_token),
    CONSTRAINT fk_github_oauth_states_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE
);

CREATE INDEX idx_github_oauth_states_expires ON github_oauth_states (expires_at);

CREATE INDEX idx_commits_repo_committed ON commits (repository_id, committed_at);
CREATE INDEX idx_prs_repo_state_merged ON pull_requests (repository_id, state, merged_at);
CREATE INDEX idx_issues_proj_status_resolved ON issues (project_id, status, resolved_at);
CREATE INDEX idx_tasks_proj_status_due ON tasks (project_id, status, due_date);
