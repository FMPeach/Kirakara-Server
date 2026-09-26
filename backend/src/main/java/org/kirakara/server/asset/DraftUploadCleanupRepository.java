package org.kirakara.server.asset;

import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class DraftUploadCleanupRepository {

    private final JdbcClient jdbcClient;

    DraftUploadCleanupRepository(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    void enqueueForSubmission(long submissionId) {
        jdbcClient.sql("""
                INSERT INTO draft_upload_cleanup_requests (
                    upload_session_id, submission_id, requested_at
                )
                SELECT upload.id, upload.submission_id, submission.deleted_at
                FROM upload_sessions upload
                JOIN submissions submission ON submission.id = upload.submission_id
                WHERE upload.submission_id = :submissionId
                  AND submission.deleted_at IS NOT NULL
                  AND upload.state <> 'DELETED'
                ON CONFLICT (upload_session_id) DO NOTHING
                """)
                .param("submissionId", submissionId)
                .update();
    }

    int enqueueMissing() {
        return jdbcClient.sql("""
                INSERT INTO draft_upload_cleanup_requests (
                    upload_session_id, submission_id, requested_at
                )
                SELECT upload.id, upload.submission_id, submission.deleted_at
                FROM upload_sessions upload
                JOIN submissions submission ON submission.id = upload.submission_id
                WHERE submission.deleted_at IS NOT NULL
                  AND upload.state <> 'DELETED'
                ON CONFLICT (upload_session_id) DO NOTHING
                """)
                .update();
    }

    List<UUID> claimDue(int limit, Duration gracePeriod, Duration processingLease) {
        return jdbcClient.sql("""
                WITH due AS (
                    SELECT request.upload_session_id
                    FROM draft_upload_cleanup_requests request
                    JOIN upload_sessions upload ON upload.id = request.upload_session_id
                    JOIN submissions submission ON submission.id = upload.submission_id
                    WHERE submission.deleted_at IS NOT NULL
                      AND GREATEST(submission.deleted_at, upload.expires_at)
                            + CAST(:gracePeriod AS interval) <= CURRENT_TIMESTAMP
                      AND (
                          request.state IN ('PENDING', 'FAILED')
                          OR (
                              request.state = 'PURGING'
                              AND request.processing_started_at
                                    < CURRENT_TIMESTAMP - CAST(:processingLease AS interval)
                          )
                      )
                    ORDER BY GREATEST(submission.deleted_at, upload.expires_at),
                             request.upload_session_id
                    FOR UPDATE OF request SKIP LOCKED
                    LIMIT :limit
                )
                UPDATE draft_upload_cleanup_requests request
                SET state = 'PURGING',
                    processing_started_at = CURRENT_TIMESTAMP,
                    attempt_count = attempt_count + 1,
                    last_error = NULL
                FROM due
                WHERE request.upload_session_id = due.upload_session_id
                RETURNING request.upload_session_id
                """)
                .param("gracePeriod", interval(gracePeriod, true))
                .param("processingLease", interval(processingLease, false))
                .param("limit", limit)
                .query(UUID.class)
                .list();
    }

    Optional<DraftUploadCleanupCandidate> lockClaimed(UUID uploadSessionId) {
        return jdbcClient.sql("""
                SELECT request.submission_id AS request_submission_id,
                       upload.submission_id AS upload_submission_id,
                       upload.id, upload.storage_mode,
                       upload.s3_endpoint, upload.s3_region,
                       upload.s3_bucket, upload.s3_path_style,
                       upload.object_key, upload.public_uri, upload.state,
                       submission.deleted_at IS NOT NULL AS submission_deleted
                FROM draft_upload_cleanup_requests request
                JOIN upload_sessions upload ON upload.id = request.upload_session_id
                JOIN submissions submission ON submission.id = upload.submission_id
                WHERE request.upload_session_id = :uploadSessionId
                  AND request.state = 'PURGING'
                FOR UPDATE OF request, upload
                """)
                .param("uploadSessionId", uploadSessionId)
                .query((resultSet, rowNumber) -> new DraftUploadCleanupCandidate(
                        new ManagedStorageObject(
                                resultSet.getObject("id", UUID.class),
                                StorageMode.valueOf(resultSet.getString("storage_mode")),
                                resultSet.getString("s3_endpoint"),
                                resultSet.getString("s3_region"),
                                resultSet.getString("s3_bucket"),
                                resultSet.getObject("s3_path_style", Boolean.class),
                                resultSet.getString("object_key")),
                        resultSet.getLong("request_submission_id"),
                        resultSet.getLong("upload_submission_id"),
                        resultSet.getString("public_uri"),
                        resultSet.getString("state"),
                        resultSet.getBoolean("submission_deleted")))
                .optional();
    }

    boolean hasCatalogOrForeignSubmissionReference(DraftUploadCleanupCandidate candidate) {
        return jdbcClient.sql("""
                SELECT
                    EXISTS (
                        SELECT 1
                        FROM asset_locations location
                        WHERE location.upload_session_id = :uploadSessionId
                           OR location.uri = :publicUri
                           OR right(location.uri, length(:objectKey)) = :objectKey
                    )
                    OR EXISTS (
                        SELECT 1
                        FROM submission_files file
                        WHERE file.submission_id <> :submissionId
                          AND (
                              file.upload_session_id = :uploadSessionId
                              OR file.uri = :publicUri
                              OR right(file.uri, length(:objectKey)) = :objectKey
                          )
                    )
                    OR EXISTS (
                        SELECT 1
                        FROM song_revisions revision
                        WHERE revision.source_submission_id = :submissionId
                    )
                """)
                .param("uploadSessionId", candidate.object().uploadSessionId())
                .param("publicUri", candidate.publicUri())
                .param("objectKey", candidate.object().objectKey())
                .param("submissionId", candidate.uploadSubmissionId())
                .query(Boolean.class)
                .single();
    }

    void complete(UUID uploadSessionId) {
        jdbcClient.sql("""
                UPDATE upload_sessions
                SET state = 'DELETED', deleted_at = CURRENT_TIMESTAMP
                WHERE id = :uploadSessionId AND state <> 'DELETED'
                """)
                .param("uploadSessionId", uploadSessionId)
                .update();
        jdbcClient.sql("""
                UPDATE draft_upload_cleanup_requests
                SET state = 'PURGED',
                    processing_started_at = NULL,
                    finished_at = CURRENT_TIMESTAMP,
                    last_error = NULL
                WHERE upload_session_id = :uploadSessionId
                  AND state = 'PURGING'
                """)
                .param("uploadSessionId", uploadSessionId)
                .update();
    }

    void protect(UUID uploadSessionId, String reason) {
        jdbcClient.sql("""
                UPDATE draft_upload_cleanup_requests
                SET state = 'PROTECTED',
                    processing_started_at = NULL,
                    finished_at = CURRENT_TIMESTAMP,
                    last_error = :reason
                WHERE upload_session_id = :uploadSessionId
                  AND state = 'PURGING'
                """)
                .param("uploadSessionId", uploadSessionId)
                .param("reason", reason)
                .update();
    }

    void fail(UUID uploadSessionId, String error) {
        jdbcClient.sql("""
                UPDATE draft_upload_cleanup_requests
                SET state = 'FAILED',
                    processing_started_at = NULL,
                    last_error = :error
                WHERE upload_session_id = :uploadSessionId
                  AND state = 'PURGING'
                """)
                .param("uploadSessionId", uploadSessionId)
                .param("error", error)
                .update();
    }

    private static String interval(Duration duration, boolean allowZero) {
        long seconds = duration == null ? 0 : duration.toSeconds();
        return Math.max(seconds, allowZero ? 0 : 1) + " seconds";
    }
}
