ALTER TABLE upload_sessions
    ADD CONSTRAINT uq_upload_sessions_id_submission
    UNIQUE (id, submission_id);

CREATE INDEX idx_upload_sessions_submission
    ON upload_sessions (submission_id, id);

CREATE INDEX idx_submissions_deleted
    ON submissions (deleted_at, id)
    WHERE deleted_at IS NOT NULL;

CREATE TABLE draft_upload_cleanup_requests (
    upload_session_id UUID PRIMARY KEY,
    submission_id BIGINT NOT NULL,
    state VARCHAR(16) NOT NULL DEFAULT 'PENDING'
        CHECK (state IN ('PENDING', 'PURGING', 'PURGED', 'FAILED', 'PROTECTED')),
    requested_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    processing_started_at TIMESTAMPTZ,
    finished_at TIMESTAMPTZ,
    attempt_count INTEGER NOT NULL DEFAULT 0 CHECK (attempt_count >= 0),
    last_error TEXT,
    CONSTRAINT fk_draft_upload_cleanup_owner
        FOREIGN KEY (upload_session_id, submission_id)
        REFERENCES upload_sessions (id, submission_id) ON DELETE CASCADE
);

CREATE INDEX idx_draft_upload_cleanup_due
    ON draft_upload_cleanup_requests (state, requested_at, upload_session_id);

INSERT INTO draft_upload_cleanup_requests (
    upload_session_id, submission_id, requested_at
)
SELECT upload.id, upload.submission_id, submission.deleted_at
FROM upload_sessions upload
JOIN submissions submission ON submission.id = upload.submission_id
WHERE submission.deleted_at IS NOT NULL
  AND upload.state <> 'DELETED'
ON CONFLICT (upload_session_id) DO NOTHING;
