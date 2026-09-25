ALTER TABLE asset_locations
    ADD COLUMN upload_session_id UUID REFERENCES upload_sessions (id) ON DELETE SET NULL;

CREATE INDEX idx_asset_locations_upload_session
    ON asset_locations (upload_session_id)
    WHERE upload_session_id IS NOT NULL;

UPDATE asset_locations location
SET upload_session_id = candidate.id
FROM upload_sessions candidate
WHERE location.upload_session_id IS NULL
  AND candidate.provider = location.provider
  AND candidate.public_uri = location.uri
  AND NOT EXISTS (
      SELECT 1
      FROM upload_sessions duplicate
      WHERE duplicate.provider = candidate.provider
        AND duplicate.public_uri = candidate.public_uri
        AND duplicate.id <> candidate.id
  );

ALTER TABLE upload_sessions
    DROP CONSTRAINT upload_sessions_state_check;

ALTER TABLE upload_sessions
    ADD CONSTRAINT upload_sessions_state_check CHECK (state IN (
        'PREPARED', 'UPLOADING', 'UPLOADED',
        'CONFIRMED', 'FAILED', 'EXPIRED', 'DELETED'
    )),
    ADD COLUMN deleted_at TIMESTAMPTZ;

CREATE TABLE song_deletion_requests (
    song_id BIGINT PRIMARY KEY REFERENCES songs (id) ON DELETE CASCADE,
    requested_by BIGINT REFERENCES app_users (id) ON DELETE SET NULL,
    previous_status VARCHAR(32) NOT NULL
        CHECK (previous_status IN ('DRAFT', 'PUBLISHED', 'HIDDEN')),
    state VARCHAR(16) NOT NULL DEFAULT 'PENDING'
        CHECK (state IN ('PENDING', 'PURGING', 'PURGED', 'FAILED', 'CANCELLED')),
    requested_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    purge_after TIMESTAMPTZ NOT NULL,
    processing_started_at TIMESTAMPTZ,
    purged_at TIMESTAMPTZ,
    attempt_count INTEGER NOT NULL DEFAULT 0 CHECK (attempt_count >= 0),
    last_error TEXT,
    CONSTRAINT ck_song_deletion_timestamps CHECK (purge_after > requested_at)
);

CREATE INDEX idx_song_deletion_due
    ON song_deletion_requests (state, purge_after, song_id);
