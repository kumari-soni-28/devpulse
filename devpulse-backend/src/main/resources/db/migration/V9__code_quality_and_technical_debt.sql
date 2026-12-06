-- =============================================================================
-- DevPulse Platform - Code Quality Analyzer & Technical Debt Management (V9)
-- =============================================================================

CREATE TABLE analysis_integrations (
    id                          BIGSERIAL PRIMARY KEY,
    project_id                  BIGINT        NOT NULL,
    provider                    VARCHAR(40)   NOT NULL,
    server_url                  VARCHAR(500),
    project_key                 VARCHAR(255),
    organization                VARCHAR(150),
    branch_name                 VARCHAR(120),
    encrypted_token             VARCHAR(1000),
    auto_sync_enabled           BOOLEAN       NOT NULL DEFAULT FALSE,
    enabled                     BOOLEAN       NOT NULL DEFAULT TRUE,
    last_sync_status            VARCHAR(30)   NOT NULL DEFAULT 'UNCONFIGURED',
    last_sync_error             VARCHAR(1000),
    last_synced_at              TIMESTAMP WITH TIME ZONE,
    last_successful_analysis_at TIMESTAMP WITH TIME ZONE,
    created_by_id               BIGINT,
    created_at                  TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at                  TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uk_analysis_integrations_project_provider UNIQUE (project_id, provider),
    CONSTRAINT fk_analysis_integrations_project FOREIGN KEY (project_id) REFERENCES projects (id) ON DELETE CASCADE,
    CONSTRAINT fk_analysis_integrations_created_by FOREIGN KEY (created_by_id) REFERENCES users (id) ON DELETE SET NULL
);

CREATE INDEX idx_analysis_integrations_project_id ON analysis_integrations (project_id);
CREATE INDEX idx_analysis_integrations_auto_sync ON analysis_integrations (enabled, auto_sync_enabled);

CREATE TABLE code_quality_snapshots (
    id                          BIGSERIAL PRIMARY KEY,
    project_id                  BIGINT        NOT NULL,
    repository_id               BIGINT,
    source_tool                 VARCHAR(40)   NOT NULL,
    programming_language        VARCHAR(60),
    branch_name                 VARCHAR(120),
    analysis_status             VARCHAR(30)   NOT NULL,
    quality_score               DOUBLE PRECISION,
    quality_gate_status         VARCHAR(30)   NOT NULL DEFAULT 'NOT_EVALUATED',
    total_issues                INTEGER,
    bugs_count                  INTEGER,
    vulnerabilities_count       INTEGER,
    code_smells_count           INTEGER,
    critical_issues_count       INTEGER,
    high_issues_count           INTEGER,
    medium_issues_count         INTEGER,
    low_issues_count            INTEGER,
    info_issues_count           INTEGER,
    duplication_percentage      DOUBLE PRECISION,
    duplicated_lines            INTEGER,
    lines_of_code               INTEGER,
    test_coverage_percentage    DOUBLE PRECISION,
    technical_debt_minutes      INTEGER,
    maintainability_rating      VARCHAR(5),
    reliability_rating          VARCHAR(5),
    security_rating             VARCHAR(5),
    metric_sources_json         VARCHAR(4000),
    analyzed_at                 TIMESTAMP WITH TIME ZONE NOT NULL,
    created_at                  TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at                  TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_cq_snapshots_project FOREIGN KEY (project_id) REFERENCES projects (id) ON DELETE CASCADE,
    CONSTRAINT fk_cq_snapshots_repository FOREIGN KEY (repository_id) REFERENCES repositories (id) ON DELETE SET NULL
);

CREATE INDEX idx_cq_snapshots_project_analyzed ON code_quality_snapshots (project_id, analyzed_at);
CREATE INDEX idx_cq_snapshots_repo_analyzed ON code_quality_snapshots (repository_id, analyzed_at);
CREATE INDEX idx_cq_snapshots_source_tool ON code_quality_snapshots (source_tool);
CREATE INDEX idx_cq_snapshots_language ON code_quality_snapshots (programming_language);

CREATE TABLE code_issues (
    id                   BIGSERIAL PRIMARY KEY,
    project_id           BIGINT        NOT NULL,
    repository_id        BIGINT,
    assignee_id          BIGINT,
    resolved_by_id       BIGINT,
    external_issue_key   VARCHAR(180)  NOT NULL,
    rule_id              VARCHAR(140),
    title                VARCHAR(255)  NOT NULL,
    description          VARCHAR(4000),
    file_path            VARCHAR(500),
    line_number          INTEGER,
    programming_language VARCHAR(60),
    category             VARCHAR(40)   NOT NULL,
    severity             VARCHAR(30)   NOT NULL,
    detection_source     VARCHAR(40)   NOT NULL,
    status               VARCHAR(30)   NOT NULL DEFAULT 'OPEN',
    remediation_minutes  INTEGER,
    effort_estimated     BOOLEAN       NOT NULL DEFAULT FALSE,
    resolution_notes     VARCHAR(2000),
    first_detected_at    TIMESTAMP WITH TIME ZONE NOT NULL,
    last_detected_at     TIMESTAMP WITH TIME ZONE NOT NULL,
    resolved_at          TIMESTAMP WITH TIME ZONE,
    created_at           TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at           TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uk_code_issues_project_source_ext UNIQUE (project_id, detection_source, external_issue_key),
    CONSTRAINT fk_code_issues_project FOREIGN KEY (project_id) REFERENCES projects (id) ON DELETE CASCADE,
    CONSTRAINT fk_code_issues_repository FOREIGN KEY (repository_id) REFERENCES repositories (id) ON DELETE SET NULL,
    CONSTRAINT fk_code_issues_assignee FOREIGN KEY (assignee_id) REFERENCES users (id) ON DELETE SET NULL,
    CONSTRAINT fk_code_issues_resolved_by FOREIGN KEY (resolved_by_id) REFERENCES users (id) ON DELETE SET NULL
);

CREATE INDEX idx_code_issues_project_status ON code_issues (project_id, status);
CREATE INDEX idx_code_issues_repo_severity ON code_issues (repository_id, severity);
CREATE INDEX idx_code_issues_assignee_id ON code_issues (assignee_id);
CREATE INDEX idx_code_issues_category ON code_issues (category);
CREATE INDEX idx_code_issues_detection_source ON code_issues (detection_source);
CREATE INDEX idx_code_issues_language ON code_issues (programming_language);

CREATE TABLE technical_debt_records (
    id                   BIGSERIAL PRIMARY KEY,
    project_id           BIGINT        NOT NULL,
    repository_id        BIGINT,
    code_issue_id        BIGINT,
    assignee_id          BIGINT,
    created_by_id        BIGINT,
    title                VARCHAR(255)  NOT NULL,
    description          VARCHAR(4000),
    programming_language VARCHAR(60),
    severity             VARCHAR(30)   NOT NULL,
    category             VARCHAR(40)   NOT NULL,
    source_tool          VARCHAR(40)   NOT NULL,
    estimated_minutes    INTEGER,
    is_estimated         BOOLEAN       NOT NULL DEFAULT FALSE,
    remaining_minutes    INTEGER,
    remediation_status   VARCHAR(30)   NOT NULL DEFAULT 'OPEN',
    notes                VARCHAR(2000),
    resolved_at          TIMESTAMP WITH TIME ZONE,
    created_at           TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at           TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uk_tech_debt_code_issue UNIQUE (code_issue_id),
    CONSTRAINT fk_tech_debt_project FOREIGN KEY (project_id) REFERENCES projects (id) ON DELETE CASCADE,
    CONSTRAINT fk_tech_debt_repository FOREIGN KEY (repository_id) REFERENCES repositories (id) ON DELETE SET NULL,
    CONSTRAINT fk_tech_debt_code_issue FOREIGN KEY (code_issue_id) REFERENCES code_issues (id) ON DELETE CASCADE,
    CONSTRAINT fk_tech_debt_assignee FOREIGN KEY (assignee_id) REFERENCES users (id) ON DELETE SET NULL,
    CONSTRAINT fk_tech_debt_created_by FOREIGN KEY (created_by_id) REFERENCES users (id) ON DELETE SET NULL
);

CREATE INDEX idx_tech_debt_project_status ON technical_debt_records (project_id, remediation_status);
CREATE INDEX idx_tech_debt_repo_id ON technical_debt_records (repository_id);
CREATE INDEX idx_tech_debt_language ON technical_debt_records (programming_language);
CREATE INDEX idx_tech_debt_severity ON technical_debt_records (severity);
CREATE INDEX idx_tech_debt_assignee_id ON technical_debt_records (assignee_id);

CREATE TABLE quality_gate_configurations (
    id                           BIGSERIAL PRIMARY KEY,
    project_id                   BIGINT  NOT NULL,
    max_critical_issues          INTEGER,
    max_high_issues              INTEGER,
    min_test_coverage            DOUBLE PRECISION,
    max_duplication_percentage   DOUBLE PRECISION,
    max_technical_debt_minutes   INTEGER,
    enforce_sonar_quality_gate   BOOLEAN NOT NULL DEFAULT TRUE,
    updated_by_id                BIGINT,
    created_at                   TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at                   TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uk_quality_gate_project UNIQUE (project_id),
    CONSTRAINT fk_quality_gate_project FOREIGN KEY (project_id) REFERENCES projects (id) ON DELETE CASCADE,
    CONSTRAINT fk_quality_gate_updated_by FOREIGN KEY (updated_by_id) REFERENCES users (id) ON DELETE SET NULL
);
