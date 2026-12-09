-- =============================================================================
-- DevPulse Platform - AI-Powered Code Review Assistant (V12)
-- =============================================================================

CREATE TABLE ai_code_reviews (
    id                 BIGSERIAL PRIMARY KEY,
    project_id         BIGINT        NOT NULL,
    repository_id      BIGINT        NOT NULL,
    pull_request_id    BIGINT        NOT NULL,
    requested_by_id    BIGINT,
    pr_number          INTEGER       NOT NULL,
    pr_title           VARCHAR(255)  NOT NULL,
    provider           VARCHAR(60)   NOT NULL,
    model              VARCHAR(100)  NOT NULL,
    status             VARCHAR(30)   NOT NULL DEFAULT 'COMPLETED',
    advisory_notice    VARCHAR(400)  NOT NULL,
    summary            VARCHAR(4000),
    files_analyzed     INTEGER       NOT NULL DEFAULT 0,
    findings_count     INTEGER       NOT NULL DEFAULT 0,
    critical_count     INTEGER       NOT NULL DEFAULT 0,
    high_count         INTEGER       NOT NULL DEFAULT 0,
    medium_count       INTEGER       NOT NULL DEFAULT 0,
    low_count          INTEGER       NOT NULL DEFAULT 0,
    secrets_redacted   INTEGER       NOT NULL DEFAULT 0,
    diff_truncated     BOOLEAN       NOT NULL DEFAULT FALSE,
    error_message      VARCHAR(1000),
    created_at         TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at         TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_ai_reviews_project FOREIGN KEY (project_id) REFERENCES projects (id) ON DELETE CASCADE,
    CONSTRAINT fk_ai_reviews_repo FOREIGN KEY (repository_id) REFERENCES repositories (id) ON DELETE CASCADE,
    CONSTRAINT fk_ai_reviews_pr FOREIGN KEY (pull_request_id) REFERENCES pull_requests (id) ON DELETE CASCADE,
    CONSTRAINT fk_ai_reviews_user FOREIGN KEY (requested_by_id) REFERENCES users (id) ON DELETE SET NULL
);

CREATE INDEX idx_ai_reviews_project_created ON ai_code_reviews (project_id, created_at);
CREATE INDEX idx_ai_reviews_pr ON ai_code_reviews (pull_request_id, created_at);
CREATE INDEX idx_ai_reviews_status ON ai_code_reviews (status);

CREATE TABLE ai_review_findings (
    id                  BIGSERIAL PRIMARY KEY,
    review_id           BIGINT        NOT NULL,
    severity            VARCHAR(20)   NOT NULL,
    category            VARCHAR(40)   NOT NULL,
    status              VARCHAR(20)   NOT NULL DEFAULT 'OPEN',
    title               VARCHAR(250)  NOT NULL,
    description         VARCHAR(2000) NOT NULL,
    file_path           VARCHAR(500),
    line_reference      VARCHAR(60),
    suggestion          VARCHAR(2000) NOT NULL,
    reviewed_by_id      BIGINT,
    reviewed_at         TIMESTAMP WITH TIME ZONE,
    created_at          TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at          TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_ai_findings_review FOREIGN KEY (review_id) REFERENCES ai_code_reviews (id) ON DELETE CASCADE,
    CONSTRAINT fk_ai_findings_reviewer FOREIGN KEY (reviewed_by_id) REFERENCES users (id) ON DELETE SET NULL
);

CREATE INDEX idx_ai_findings_review_sev ON ai_review_findings (review_id, severity, status);
