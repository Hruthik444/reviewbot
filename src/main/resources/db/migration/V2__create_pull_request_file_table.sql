CREATE TABLE pull_request_file (
                                   id BIGSERIAL PRIMARY KEY,

                                   review_job_id BIGINT NOT NULL,

                                   filename VARCHAR(1000) NOT NULL,
                                   file_status VARCHAR(50),
                                   additions INTEGER NOT NULL DEFAULT 0,
                                   deletions INTEGER NOT NULL DEFAULT 0,
                                   patch TEXT,

                                   created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,

                                   CONSTRAINT fk_pull_request_file_review_job
                                       FOREIGN KEY (review_job_id)
                                           REFERENCES review_job(id)
                                           ON DELETE CASCADE
);