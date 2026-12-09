-- =============================================================================
-- DevPulse Platform - Agile Sprints & Task Status History (V11)
-- =============================================================================

CREATE TABLE sprints (
    id            BIGSERIAL PRIMARY KEY,
    project_id    BIGINT        NOT NULL,
    name          VARCHAR(150)  NOT NULL,
    goal          VARCHAR(1000),
    status        VARCHAR(30)   NOT NULL DEFAULT 'PLANNED',
    start_date    DATE          NOT NULL,
    end_date      DATE          NOT NULL,
    started_at    TIMESTAMP WITH TIME ZONE,
    completed_at  TIMESTAMP WITH TIME ZONE,
    created_by_id BIGINT,
    created_at    TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at    TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_sprints_project FOREIGN KEY (project_id) REFERENCES projects (id) ON DELETE CASCADE,
    CONSTRAINT fk_sprints_created_by FOREIGN KEY (created_by_id) REFERENCES users (id) ON DELETE SET NULL
);

CREATE INDEX idx_sprints_project_status ON sprints (project_id, status);
CREATE INDEX idx_sprints_dates ON sprints (start_date, end_date);

ALTER TABLE tasks ADD COLUMN sprint_id BIGINT;
ALTER TABLE tasks
    ADD CONSTRAINT fk_tasks_sprint FOREIGN KEY (sprint_id) REFERENCES sprints (id) ON DELETE SET NULL;
CREATE INDEX idx_tasks_sprint_id ON tasks (sprint_id);

CREATE TABLE task_histories (
    id            BIGSERIAL PRIMARY KEY,
    task_id       BIGINT      NOT NULL,
    sprint_id     BIGINT,
    changed_by_id BIGINT,
    from_status   VARCHAR(30),
    to_status     VARCHAR(30) NOT NULL,
    notes         VARCHAR(500),
    recorded_at   TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    created_at    TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at    TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_task_histories_task FOREIGN KEY (task_id) REFERENCES tasks (id) ON DELETE CASCADE,
    CONSTRAINT fk_task_histories_sprint FOREIGN KEY (sprint_id) REFERENCES sprints (id) ON DELETE SET NULL,
    CONSTRAINT fk_task_histories_user FOREIGN KEY (changed_by_id) REFERENCES users (id) ON DELETE SET NULL
);

CREATE INDEX idx_task_histories_task_recorded ON task_histories (task_id, recorded_at);
CREATE INDEX idx_task_histories_sprint_recorded ON task_histories (sprint_id, recorded_at);
