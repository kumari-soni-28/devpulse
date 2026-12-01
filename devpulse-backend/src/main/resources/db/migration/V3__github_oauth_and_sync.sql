-- =============================================================================
-- DevPulse Platform - GitHub OAuth Connections & Extended Sync Metadata (V3)
-- =============================================================================

ALTER TABLE repositories ADD COLUMN github_owner VARCHAR(120);
ALTER TABLE repositories ADD COLUMN auto_sync_enabled BOOLEAN NOT NULL DEFAULT TRUE;

ALTER TABLE issues ADD COLUMN external_issue_number INTEGER;
ALTER TABLE issues ADD COLUMN external_url VARCHAR(500);

ALTER TABLE issues
    ADD CONSTRAINT uk_issues_repo_ext_num UNIQUE (repository_id, external_issue_number);

CREATE TABLE github_connections (
    id                     BIGSERIAL PRIMARY KEY,
    user_id                BIGINT        NOT NULL,
    github_user_id         BIGINT        NOT NULL,
    github_login           VARCHAR(100)  NOT NULL,
    avatar_url             VARCHAR(500),
    encrypted_access_token VARCHAR(1000) NOT NULL,
    token_scope            VARCHAR(255),
    connected_at           TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    created_at             TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at             TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uk_github_connections_user UNIQUE (user_id),
    CONSTRAINT fk_github_connections_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE
);

CREATE INDEX idx_github_connections_login ON github_connections (github_login);
