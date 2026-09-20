CREATE TABLE storage_settings (
    id SMALLINT PRIMARY KEY CHECK (id = 1),
    active_mode VARCHAR(16) NOT NULL DEFAULT 'LOCAL'
        CHECK (active_mode IN ('LOCAL', 'S3')),
    local_public_base_uri TEXT NOT NULL DEFAULT '/media/'
        CHECK (btrim(local_public_base_uri) <> ''),
    s3_endpoint TEXT,
    s3_region VARCHAR(64),
    s3_bucket TEXT,
    s3_key_prefix TEXT NOT NULL DEFAULT '',
    s3_public_base_uri TEXT,
    s3_path_style BOOLEAN NOT NULL DEFAULT TRUE,
    updated_by BIGINT,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

INSERT INTO storage_settings (id) VALUES (1);

CREATE TABLE upload_sessions (
    id UUID PRIMARY KEY,
    submission_id BIGINT NOT NULL REFERENCES submissions (id) ON DELETE CASCADE,
    submitter_id BIGINT NOT NULL REFERENCES app_users (id) ON DELETE CASCADE,
    asset_type VARCHAR(16) NOT NULL
        CHECK (asset_type IN ('video', 'vocal', 'inst', 'cover', 'krl')),
    storage_mode VARCHAR(16) NOT NULL CHECK (storage_mode IN ('LOCAL', 'S3')),
    provider VARCHAR(16) NOT NULL CHECK (provider IN ('local', 's3')),
    s3_endpoint TEXT,
    s3_region VARCHAR(64),
    s3_bucket TEXT,
    s3_path_style BOOLEAN,
    object_key TEXT NOT NULL CHECK (btrim(object_key) <> ''),
    public_uri TEXT NOT NULL CHECK (btrim(public_uri) <> ''),
    original_filename TEXT NOT NULL CHECK (btrim(original_filename) <> ''),
    mime_type TEXT NOT NULL CHECK (btrim(mime_type) <> ''),
    expected_size BIGINT NOT NULL CHECK (expected_size > 0),
    actual_size BIGINT CHECK (actual_size > 0),
    sha256 VARCHAR(64) CHECK (
        sha256 ~ '^[0-9a-f]{64}$'
        AND sha256 <> repeat('0', 64)
    ),
    state VARCHAR(16) NOT NULL DEFAULT 'PREPARED'
        CHECK (state IN (
            'PREPARED', 'UPLOADING', 'UPLOADED',
            'CONFIRMED', 'FAILED', 'EXPIRED'
        )),
    expires_at TIMESTAMPTZ NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    confirmed_at TIMESTAMPTZ,
    CONSTRAINT uq_upload_sessions_object UNIQUE (provider, object_key),
    CONSTRAINT ck_upload_sessions_s3_snapshot CHECK (
        (storage_mode = 'LOCAL'
            AND s3_endpoint IS NULL
            AND s3_region IS NULL
            AND s3_bucket IS NULL
            AND s3_path_style IS NULL)
        OR (storage_mode = 'S3'
            AND s3_endpoint IS NOT NULL
            AND s3_region IS NOT NULL
            AND s3_bucket IS NOT NULL
            AND s3_path_style IS NOT NULL)
    )
);

CREATE INDEX idx_upload_sessions_owner
    ON upload_sessions (submitter_id, submission_id, created_at DESC);
CREATE INDEX idx_upload_sessions_expiry
    ON upload_sessions (state, expires_at);

ALTER TABLE submission_files
    ADD COLUMN mime_type TEXT,
    ADD COLUMN upload_session_id UUID REFERENCES upload_sessions (id) ON DELETE SET NULL;

CREATE UNIQUE INDEX uq_submission_files_upload_session
    ON submission_files (upload_session_id)
    WHERE upload_session_id IS NOT NULL;
