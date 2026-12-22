-- One summary per completed AI review, linked to its originating job.
CREATE TABLE review_result (
    job_id BIGINT PRIMARY KEY REFERENCES review_job(id) ON DELETE CASCADE,
    summary TEXT NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

-- Each detailed finding points to a line of a changed source file.
CREATE TABLE review_finding (
    id BIGSERIAL PRIMARY KEY,
    job_id BIGINT NOT NULL REFERENCES review_result(job_id) ON DELETE CASCADE,
    filename TEXT NOT NULL,
    line_number INTEGER NOT NULL CHECK (line_number > 0), -- GitHub lines are one-based.
    severity TEXT NOT NULL,
    message TEXT NOT NULL,
    suggestion TEXT
);

-- Speed up fetching every issue produced for a particular review job.
CREATE INDEX review_finding_job_idx ON review_finding(job_id);