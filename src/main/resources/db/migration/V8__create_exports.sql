CREATE TABLE exports (
                         id BIGSERIAL PRIMARY KEY,

                         owner_id BIGINT NOT NULL REFERENCES users(id),

                         status VARCHAR(20) NOT NULL,

                         created_at TIMESTAMPTZ NOT NULL,

                         completed_at TIMESTAMPTZ,

                         csv_content TEXT,

                         CONSTRAINT chk_exports_status
                             CHECK (status IN ('PENDING', 'RUNNING', 'DONE', 'FAILED'))
);

CREATE UNIQUE INDEX ux_exports_one_active
    ON exports (owner_id)
    WHERE status IN ('PENDING', 'RUNNING');