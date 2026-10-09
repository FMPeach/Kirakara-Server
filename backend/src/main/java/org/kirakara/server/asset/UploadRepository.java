package org.kirakara.server.asset;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.kirakara.server.submission.SubmissionDetail;
import org.kirakara.server.submission.SubmissionType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class UploadRepository {

    private final JdbcClient jdbcClient;

    UploadRepository(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    Optional<UploadSubmissionAccess> findSubmissionAccess(long submissionId, long actorId) {
        return jdbcClient.sql("""
                SELECT type, status,
                       submitter_id = :actorId AS owned_by_submitter,
                       reviewer_id = :actorId AS assigned_to_reviewer
                FROM submissions
                WHERE id = :submissionId
                  AND deleted_at IS NULL
                  AND (submitter_id = :actorId OR reviewer_id = :actorId)
                """)
                .param("submissionId", submissionId)
                .param("actorId", actorId)
                .query((resultSet, rowNumber) -> new UploadSubmissionAccess(
                        SubmissionType.valueOf(resultSet.getString("type")),
                        resultSet.getString("status"),
                        resultSet.getBoolean("owned_by_submitter"),
                        resultSet.getBoolean("assigned_to_reviewer")))
                .optional();
    }

    void createSession(UploadSession session) {
        jdbcClient.sql("""
                INSERT INTO upload_sessions (
                    id, submission_id, submitter_id, asset_type,
                    storage_mode, provider,
                    s3_endpoint, s3_region, s3_bucket, s3_path_style,
                    object_key, public_uri,
                    original_filename, mime_type, expected_size,
                    state, expires_at
                ) VALUES (
                    :id, :submissionId, :submitterId, :assetType,
                    :storageMode, :provider,
                    :s3Endpoint, :s3Region, :s3Bucket, :s3PathStyle,
                    :objectKey, :publicUri,
                    :originalFilename, :mimeType, :expectedSize,
                    'PREPARED', :expiresAt
                )
                """)
                .param("id", session.id())
                .param("submissionId", session.submissionId())
                .param("submitterId", session.submitterId())
                .param("assetType", session.assetType().name())
                .param("storageMode", session.storageMode().name())
                .param("provider", session.provider())
                .param("s3Endpoint", session.s3Endpoint())
                .param("s3Region", session.s3Region())
                .param("s3Bucket", session.s3Bucket())
                .param("s3PathStyle", session.s3PathStyle())
                .param("objectKey", session.objectKey())
                .param("publicUri", session.publicUri())
                .param("originalFilename", session.originalFilename())
                .param("mimeType", session.mimeType())
                .param("expectedSize", session.expectedSize())
                .param("expiresAt", Timestamp.from(session.expiresAt()))
                .update();
    }

    Optional<UploadSession> findOwnedSession(UUID uploadId, long actorId) {
        return jdbcClient.sql("""
                SELECT us.id, us.submission_id, us.submitter_id,
                       us.asset_type, us.storage_mode, us.provider,
                       us.s3_endpoint, us.s3_region, us.s3_bucket, us.s3_path_style,
                       us.object_key, us.public_uri, us.original_filename,
                       us.mime_type, us.expected_size, us.actual_size,
                       us.sha256, us.state, us.expires_at,
                       s.status AS submission_status
                FROM upload_sessions us
                JOIN submissions s ON s.id = us.submission_id
                WHERE us.id = :uploadId
                  AND us.submitter_id = :actorId
                """)
                .param("uploadId", uploadId)
                .param("actorId", actorId)
                .query((resultSet, rowNumber) -> {
                    Timestamp expiresAt = resultSet.getTimestamp("expires_at");
                    return new UploadSession(
                            resultSet.getObject("id", UUID.class),
                            resultSet.getLong("submission_id"),
                            resultSet.getLong("submitter_id"),
                            AssetType.valueOf(resultSet.getString("asset_type")),
                            StorageMode.valueOf(resultSet.getString("storage_mode")),
                            resultSet.getString("provider"),
                            resultSet.getString("s3_endpoint"),
                            resultSet.getString("s3_region"),
                            resultSet.getString("s3_bucket"),
                            resultSet.getObject("s3_path_style", Boolean.class),
                            resultSet.getString("object_key"),
                            resultSet.getString("public_uri"),
                            resultSet.getString("original_filename"),
                            resultSet.getString("mime_type"),
                            resultSet.getLong("expected_size"),
                            resultSet.getObject("actual_size", Long.class),
                            resultSet.getString("sha256"),
                            resultSet.getString("state"),
                            resultSet.getString("submission_status"),
                            expiresAt.toInstant());
                })
                .optional();
    }

    boolean markUploading(UUID uploadId, Instant expiresAt) {
        return jdbcClient.sql("""
                UPDATE upload_sessions
                SET state = 'UPLOADING',
                    expires_at = :expiresAt
                WHERE id = :uploadId
                  AND state IN ('PREPARED', 'UPLOADING')
                  AND expires_at > CURRENT_TIMESTAMP
                """)
                .param("uploadId", uploadId)
                .param("expiresAt", Timestamp.from(expiresAt))
                .update() == 1;
    }

    void markUploaded(UUID uploadId, StoredObjectMetadata metadata) {
        jdbcClient.sql("""
                UPDATE upload_sessions
                SET state = 'UPLOADED',
                    actual_size = :actualSize,
                    sha256 = :sha256
                WHERE id = :uploadId AND state = 'UPLOADING'
                """)
                .param("actualSize", metadata.size())
                .param("sha256", metadata.sha256())
                .param("uploadId", uploadId)
                .update();
    }

    void markFailed(UUID uploadId) {
        jdbcClient.sql("""
                UPDATE upload_sessions
                SET state = 'FAILED'
                WHERE id = :uploadId AND state <> 'CONFIRMED'
                """)
                .param("uploadId", uploadId)
                .update();
    }

    void markExpired(UUID uploadId) {
        jdbcClient.sql("""
                UPDATE upload_sessions
                SET state = 'EXPIRED'
                WHERE id = :uploadId AND state IN ('PREPARED', 'UPLOADING', 'UPLOADED')
                """)
                .param("uploadId", uploadId)
                .update();
    }

    String upsertSubmissionFile(UploadSession session, StoredObjectMetadata metadata) {
        return jdbcClient.sql("""
                INSERT INTO submission_files (
                    submission_id, type, provider, uri,
                    original_filename, mime_type, size, sha256,
                    state, upload_session_id
                ) VALUES (
                    :submissionId, :type, :provider, :uri,
                    :originalFilename, :mimeType, :size, :sha256,
                    'READY', :uploadSessionId
                )
                ON CONFLICT (submission_id, type) DO UPDATE SET
                    provider = EXCLUDED.provider,
                    uri = EXCLUDED.uri,
                    original_filename = EXCLUDED.original_filename,
                    mime_type = EXCLUDED.mime_type,
                    size = EXCLUDED.size,
                    sha256 = EXCLUDED.sha256,
                    state = 'READY',
                    upload_session_id = EXCLUDED.upload_session_id,
                    created_at = CURRENT_TIMESTAMP
                RETURNING id
                """)
                .param("submissionId", session.submissionId())
                .param("type", session.assetType().name())
                .param("provider", session.provider())
                .param("uri", session.publicUri())
                .param("originalFilename", session.originalFilename())
                .param("mimeType", metadata.mimeType())
                .param("size", metadata.size())
                .param("sha256", metadata.sha256())
                .param("uploadSessionId", session.id())
                .query(String.class)
                .single();
    }

    String upsertExternalFile(
            long submissionId,
            AssetType type,
            String uri,
            String originalFilename,
            StoredObjectMetadata metadata) {
        return jdbcClient.sql("""
                INSERT INTO submission_files (
                    submission_id, type, provider, uri,
                    original_filename, mime_type, size, sha256, state
                ) VALUES (
                    :submissionId, :type, 'http', :uri,
                    :originalFilename, :mimeType, :size, NULL, 'READY'
                )
                ON CONFLICT (submission_id, type) DO UPDATE SET
                    provider = 'http',
                    uri = EXCLUDED.uri,
                    original_filename = EXCLUDED.original_filename,
                    mime_type = EXCLUDED.mime_type,
                    size = EXCLUDED.size,
                    sha256 = NULL,
                    state = 'READY',
                    upload_session_id = NULL,
                    created_at = CURRENT_TIMESTAMP
                RETURNING id
                """)
                .param("submissionId", submissionId)
                .param("type", type.name())
                .param("uri", uri)
                .param("originalFilename", originalFilename)
                .param("mimeType", metadata.mimeType())
                .param("size", metadata.size())
                .query(String.class)
                .single();
    }

    void markConfirmed(UUID uploadId) {
        jdbcClient.sql("""
                UPDATE upload_sessions
                SET state = 'CONFIRMED', confirmed_at = CURRENT_TIMESTAMP
                WHERE id = :uploadId AND state IN ('PREPARED', 'UPLOADED')
                """)
                .param("uploadId", uploadId)
                .update();
    }

    Optional<SubmissionDetail.FileRef> findSubmissionFile(long submissionId, AssetType type) {
        return jdbcClient.sql("""
                SELECT id, type, provider, uri, original_filename,
                       mime_type, size, sha256, state
                FROM submission_files
                WHERE submission_id = :submissionId AND type = :type
                """)
                .param("submissionId", submissionId)
                .param("type", type.name())
                .query((resultSet, rowNumber) -> new SubmissionDetail.FileRef(
                        Long.toString(resultSet.getLong("id")),
                        resultSet.getString("type"),
                        resultSet.getString("provider"),
                        resultSet.getString("uri"),
                        resultSet.getString("original_filename"),
                        resultSet.getString("mime_type"),
                        resultSet.getLong("size"),
                        resultSet.getString("sha256"),
                        resultSet.getString("state")))
                .optional();
    }
}
