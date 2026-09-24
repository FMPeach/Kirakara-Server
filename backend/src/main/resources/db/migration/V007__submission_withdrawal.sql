ALTER TABLE submissions
    ADD COLUMN deleted_at TIMESTAMPTZ;

CREATE INDEX idx_submissions_active_submitter_updated
    ON submissions (submitter_id, updated_at DESC, id DESC)
    WHERE deleted_at IS NULL;
