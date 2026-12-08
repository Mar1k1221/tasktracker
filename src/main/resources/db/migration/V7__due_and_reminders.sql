ALTER TABLE tasks
    ADD COLUMN due_at TIMESTAMPTZ;

CREATE TABLE reminders (
                           id BIGSERIAL PRIMARY KEY,
                           task_id BIGINT NOT NULL REFERENCES tasks (id) ON DELETE CASCADE,
                           owner_id BIGINT NOT NULL REFERENCES users (id),
                           due_at TIMESTAMPTZ NOT NULL,
                           created_at TIMESTAMPTZ NOT NULL,
                           CONSTRAINT uq_reminders_task_due
                               UNIQUE (task_id, due_at)
);