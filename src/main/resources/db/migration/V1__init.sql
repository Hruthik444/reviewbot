CREATE TABLE review_job (
                            id BIGSERIAL PRIMARY KEY,
                            delivery_id VARCHAR(100) UNIQUE NOT NULL,
                            repo_full_name VARCHAR(255) NOT NULL,
                            pr_number INT NOT NULL,
                            head_sha VARCHAR(64),
                            installation_id BIGINT,
                            status VARCHAR(20) NOT NULL DEFAULT 'PENDING',
                            created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
