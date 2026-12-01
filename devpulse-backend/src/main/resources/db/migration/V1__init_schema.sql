-- =============================================================================
-- DevPulse Platform - Initial PostgreSQL Schema (V1)
-- =============================================================================

CREATE TABLE roles (
    id          BIGSERIAL PRIMARY KEY,
    name        VARCHAR(50)  NOT NULL,
    description VARCHAR(255),
    created_at  TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at  TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uk_roles_name UNIQUE (name)
);

CREATE TABLE users (
    id              BIGSERIAL PRIMARY KEY,
    username        VARCHAR(50)  NOT NULL,
    email           VARCHAR(150) NOT NULL,
    password_hash   VARCHAR(255) NOT NULL,
    full_name       VARCHAR(120) NOT NULL,
    job_title       VARCHAR(100),
    github_username VARCHAR(100),
    avatar_url      VARCHAR(500),
    bio             VARCHAR(500),
    active          BOOLEAN NOT NULL DEFAULT TRUE,
    created_at      TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at      TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uk_users_username UNIQUE (username),
    CONSTRAINT uk_users_email UNIQUE (email),
    CONSTRAINT uk_users_github_username UNIQUE (github_username)
);

CREATE INDEX idx_users_email ON users (email);
CREATE INDEX idx_users_username ON users (username);
CREATE INDEX idx_users_active ON users (active);

CREATE TABLE user_roles (
    user_id BIGINT NOT NULL,
    role_id BIGINT NOT NULL,
    PRIMARY KEY (user_id, role_id),
    CONSTRAINT fk_user_roles_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE,
    CONSTRAINT fk_user_roles_role FOREIGN KEY (role_id) REFERENCES roles (id) ON DELETE CASCADE
);

CREATE TABLE projects (
    id              BIGSERIAL PRIMARY KEY,
    name            VARCHAR(150) NOT NULL,
    project_key     VARCHAR(20)  NOT NULL,
    description     VARCHAR(4000),
    status          VARCHAR(30)  NOT NULL,
    owner_id        BIGINT       NOT NULL,
    start_date      DATE,
    target_end_date DATE,
    created_at      TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at      TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uk_projects_project_key UNIQUE (project_key),
    CONSTRAINT fk_projects_owner FOREIGN KEY (owner_id) REFERENCES users (id)
);

CREATE INDEX idx_projects_owner_id ON projects (owner_id);
CREATE INDEX idx_projects_status ON projects (status);
CREATE INDEX idx_projects_key ON projects (project_key);

CREATE TABLE project_members (
    id           BIGSERIAL PRIMARY KEY,
    project_id   BIGINT      NOT NULL,
    user_id      BIGINT      NOT NULL,
    project_role VARCHAR(30) NOT NULL,
    joined_at    TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    created_at   TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at   TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uk_project_members_project_user UNIQUE (project_id, user_id),
    CONSTRAINT fk_project_members_project FOREIGN KEY (project_id) REFERENCES projects (id) ON DELETE CASCADE,
    CONSTRAINT fk_project_members_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE
);

CREATE INDEX idx_project_members_project_id ON project_members (project_id);
CREATE INDEX idx_project_members_user_id ON project_members (user_id);

CREATE TABLE repositories (
    id                BIGSERIAL PRIMARY KEY,
    project_id        BIGINT       NOT NULL,
    name              VARCHAR(150) NOT NULL,
    full_name         VARCHAR(255) NOT NULL,
    provider          VARCHAR(30)  NOT NULL,
    repo_url          VARCHAR(500) NOT NULL,
    default_branch    VARCHAR(100) NOT NULL DEFAULT 'main',
    primary_language  VARCHAR(80),
    description       VARCHAR(500),
    is_private        BOOLEAN      NOT NULL DEFAULT FALSE,
    stars_count       INTEGER      NOT NULL DEFAULT 0,
    forks_count       INTEGER      NOT NULL DEFAULT 0,
    open_issues_count INTEGER      NOT NULL DEFAULT 0,
    sync_status       VARCHAR(30)  NOT NULL,
    last_synced_at    TIMESTAMP WITH TIME ZONE,
    created_at        TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at        TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uk_repositories_repo_url UNIQUE (repo_url),
    CONSTRAINT uk_repositories_project_fullname UNIQUE (project_id, full_name),
    CONSTRAINT fk_repositories_project FOREIGN KEY (project_id) REFERENCES projects (id) ON DELETE CASCADE
);

CREATE INDEX idx_repositories_project_id ON repositories (project_id);
CREATE INDEX idx_repositories_sync_status ON repositories (sync_status);
CREATE INDEX idx_repositories_language ON repositories (primary_language);

CREATE TABLE commits (
    id            BIGSERIAL PRIMARY KEY,
    repository_id BIGINT       NOT NULL,
    author_id     BIGINT,
    commit_sha    VARCHAR(64)  NOT NULL,
    message       VARCHAR(4000) NOT NULL,
    author_name   VARCHAR(120) NOT NULL,
    author_email  VARCHAR(150),
    branch_name   VARCHAR(120),
    additions     INTEGER      NOT NULL DEFAULT 0,
    deletions     INTEGER      NOT NULL DEFAULT 0,
    changed_files INTEGER      NOT NULL DEFAULT 0,
    committed_at  TIMESTAMP WITH TIME ZONE NOT NULL,
    created_at    TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at    TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uk_commits_repo_sha UNIQUE (repository_id, commit_sha),
    CONSTRAINT fk_commits_repository FOREIGN KEY (repository_id) REFERENCES repositories (id) ON DELETE CASCADE,
    CONSTRAINT fk_commits_author FOREIGN KEY (author_id) REFERENCES users (id) ON DELETE SET NULL
);

CREATE INDEX idx_commits_repository_id ON commits (repository_id);
CREATE INDEX idx_commits_author_id ON commits (author_id);
CREATE INDEX idx_commits_committed_at ON commits (committed_at);

CREATE TABLE pull_requests (
    id                    BIGSERIAL PRIMARY KEY,
    repository_id         BIGINT       NOT NULL,
    author_id             BIGINT,
    pr_number             INTEGER      NOT NULL,
    title                 VARCHAR(255) NOT NULL,
    description           VARCHAR(4000),
    state                 VARCHAR(20)  NOT NULL,
    source_branch         VARCHAR(120) NOT NULL,
    target_branch         VARCHAR(120) NOT NULL,
    additions             INTEGER      NOT NULL DEFAULT 0,
    deletions             INTEGER      NOT NULL DEFAULT 0,
    review_comments_count INTEGER      NOT NULL DEFAULT 0,
    merged_at             TIMESTAMP WITH TIME ZONE,
    closed_at             TIMESTAMP WITH TIME ZONE,
    created_at            TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at            TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uk_pull_requests_repo_number UNIQUE (repository_id, pr_number),
    CONSTRAINT fk_pull_requests_repository FOREIGN KEY (repository_id) REFERENCES repositories (id) ON DELETE CASCADE,
    CONSTRAINT fk_pull_requests_author FOREIGN KEY (author_id) REFERENCES users (id) ON DELETE SET NULL
);

CREATE INDEX idx_pull_requests_repository_id ON pull_requests (repository_id);
CREATE INDEX idx_pull_requests_author_id ON pull_requests (author_id);
CREATE INDEX idx_pull_requests_state ON pull_requests (state);

CREATE TABLE issues (
    id               BIGSERIAL PRIMARY KEY,
    project_id       BIGINT       NOT NULL,
    repository_id    BIGINT,
    reporter_id      BIGINT       NOT NULL,
    assignee_id      BIGINT,
    resolved_by_id   BIGINT,
    issue_key        VARCHAR(30)  NOT NULL,
    title            VARCHAR(255) NOT NULL,
    description      VARCHAR(4000),
    issue_type       VARCHAR(30)  NOT NULL,
    status           VARCHAR(30)  NOT NULL,
    priority         VARCHAR(20)  NOT NULL,
    severity         VARCHAR(20)  NOT NULL,
    resolution_notes VARCHAR(2000),
    resolved_at      TIMESTAMP WITH TIME ZONE,
    due_date         DATE,
    created_at       TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at       TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uk_issues_issue_key UNIQUE (issue_key),
    CONSTRAINT fk_issues_project FOREIGN KEY (project_id) REFERENCES projects (id) ON DELETE CASCADE,
    CONSTRAINT fk_issues_repository FOREIGN KEY (repository_id) REFERENCES repositories (id) ON DELETE SET NULL,
    CONSTRAINT fk_issues_reporter FOREIGN KEY (reporter_id) REFERENCES users (id),
    CONSTRAINT fk_issues_assignee FOREIGN KEY (assignee_id) REFERENCES users (id) ON DELETE SET NULL,
    CONSTRAINT fk_issues_resolved_by FOREIGN KEY (resolved_by_id) REFERENCES users (id) ON DELETE SET NULL
);

CREATE INDEX idx_issues_project_id ON issues (project_id);
CREATE INDEX idx_issues_repository_id ON issues (repository_id);
CREATE INDEX idx_issues_assignee_id ON issues (assignee_id);
CREATE INDEX idx_issues_status ON issues (status);
CREATE INDEX idx_issues_priority ON issues (priority);

CREATE TABLE tasks (
    id              BIGSERIAL PRIMARY KEY,
    project_id      BIGINT       NOT NULL,
    issue_id        BIGINT,
    created_by_id   BIGINT       NOT NULL,
    assignee_id     BIGINT,
    title           VARCHAR(255) NOT NULL,
    description     VARCHAR(4000),
    status          VARCHAR(30)  NOT NULL,
    priority        VARCHAR(20)  NOT NULL,
    estimated_hours INTEGER,
    logged_hours    INTEGER,
    due_date        DATE,
    completed_at    TIMESTAMP WITH TIME ZONE,
    created_at      TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at      TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_tasks_project FOREIGN KEY (project_id) REFERENCES projects (id) ON DELETE CASCADE,
    CONSTRAINT fk_tasks_issue FOREIGN KEY (issue_id) REFERENCES issues (id) ON DELETE SET NULL,
    CONSTRAINT fk_tasks_created_by FOREIGN KEY (created_by_id) REFERENCES users (id),
    CONSTRAINT fk_tasks_assignee FOREIGN KEY (assignee_id) REFERENCES users (id) ON DELETE SET NULL
);

CREATE INDEX idx_tasks_project_id ON tasks (project_id);
CREATE INDEX idx_tasks_assignee_id ON tasks (assignee_id);
CREATE INDEX idx_tasks_status ON tasks (status);
CREATE INDEX idx_tasks_due_date ON tasks (due_date);

CREATE TABLE activity_logs (
    id            BIGSERIAL PRIMARY KEY,
    project_id    BIGINT,
    user_id       BIGINT,
    entity_type   VARCHAR(50)  NOT NULL,
    entity_id     BIGINT,
    action        VARCHAR(80)  NOT NULL,
    description   VARCHAR(500) NOT NULL,
    metadata_json VARCHAR(4000),
    created_at    TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at    TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_activity_logs_project FOREIGN KEY (project_id) REFERENCES projects (id) ON DELETE CASCADE,
    CONSTRAINT fk_activity_logs_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE SET NULL
);

CREATE INDEX idx_activity_logs_project_id ON activity_logs (project_id);
CREATE INDEX idx_activity_logs_user_id ON activity_logs (user_id);
CREATE INDEX idx_activity_logs_entity ON activity_logs (entity_type, entity_id);
CREATE INDEX idx_activity_logs_created_at ON activity_logs (created_at);

CREATE TABLE reports (
    id                    BIGSERIAL PRIMARY KEY,
    project_id            BIGINT       NOT NULL,
    generated_by_id       BIGINT       NOT NULL,
    title                 VARCHAR(200) NOT NULL,
    report_type           VARCHAR(40)  NOT NULL,
    period_start          DATE         NOT NULL,
    period_end            DATE         NOT NULL,
    total_commits         INTEGER      NOT NULL DEFAULT 0,
    total_pull_requests   INTEGER      NOT NULL DEFAULT 0,
    merged_pull_requests  INTEGER      NOT NULL DEFAULT 0,
    open_issues_count     INTEGER      NOT NULL DEFAULT 0,
    resolved_issues_count INTEGER      NOT NULL DEFAULT 0,
    completed_tasks_count INTEGER      NOT NULL DEFAULT 0,
    overdue_tasks_count   INTEGER      NOT NULL DEFAULT 0,
    summary_json          VARCHAR(8000),
    generated_at          TIMESTAMP WITH TIME ZONE NOT NULL,
    created_at            TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at            TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_reports_project FOREIGN KEY (project_id) REFERENCES projects (id) ON DELETE CASCADE,
    CONSTRAINT fk_reports_generated_by FOREIGN KEY (generated_by_id) REFERENCES users (id)
);

CREATE INDEX idx_reports_project_id ON reports (project_id);
CREATE INDEX idx_reports_generated_by_id ON reports (generated_by_id);
CREATE INDEX idx_reports_type ON reports (report_type);
