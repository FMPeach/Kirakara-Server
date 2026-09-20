package org.kirakara.server.song;

import java.sql.Timestamp;
import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class SongManagementRepository {

    private final JdbcClient jdbcClient;

    SongManagementRepository(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    SongState lockSong(long songId) {
        return jdbcClient.sql("""
                SELECT id, status, current_revision_id
                FROM songs
                WHERE id = :songId
                FOR UPDATE
                """)
                .param("songId", songId)
                .query((resultSet, rowNumber) -> new SongState(
                        resultSet.getLong("id"),
                        resultSet.getString("status"),
                        resultSet.getObject("current_revision_id", Long.class)))
                .optional()
                .orElse(null);
    }

    List<SongRevisionView> findRevisions(long songId) {
        long currentRevisionId = jdbcClient.sql(
                        "SELECT COALESCE(current_revision_id, 0) FROM songs WHERE id = :songId")
                .param("songId", songId)
                .query(Long.class)
                .single();
        return jdbcClient.sql("""
                SELECT revision.id, revision.song_id, revision.revision_number,
                       revision.status, revision.note, revision.created_by,
                       creator.display_name AS created_by_name,
                       revision.source_submission_id,
                       revision.created_at, revision.published_at
                FROM song_revisions revision
                LEFT JOIN app_users creator ON creator.id = revision.created_by
                WHERE revision.song_id = :songId
                ORDER BY revision.revision_number DESC, revision.id DESC
                """)
                .param("songId", songId)
                .query((resultSet, rowNumber) -> {
                    long revisionId = resultSet.getLong("id");
                    Long createdBy = resultSet.getObject("created_by", Long.class);
                    Long sourceSubmissionId =
                            resultSet.getObject("source_submission_id", Long.class);
                    Timestamp createdAt = resultSet.getTimestamp("created_at");
                    Timestamp publishedAt = resultSet.getTimestamp("published_at");
                    return new SongRevisionView(
                            Long.toString(revisionId),
                            Long.toString(resultSet.getLong("song_id")),
                            resultSet.getInt("revision_number"),
                            resultSet.getString("status"),
                            resultSet.getString("note"),
                            createdBy == null ? null : createdBy.toString(),
                            resultSet.getString("created_by_name"),
                            sourceSubmissionId == null ? null : sourceSubmissionId.toString(),
                            createdAt.toInstant(),
                            publishedAt == null ? null : publishedAt.toInstant(),
                            currentRevisionId == revisionId,
                            findAssets(revisionId));
                })
                .list();
    }

    RevisionState lockRevision(long songId, long revisionId) {
        return jdbcClient.sql("""
                SELECT id, song_id, status
                FROM song_revisions
                WHERE id = :revisionId AND song_id = :songId
                FOR UPDATE
                """)
                .param("revisionId", revisionId)
                .param("songId", songId)
                .query((resultSet, rowNumber) -> new RevisionState(
                        resultSet.getLong("id"),
                        resultSet.getLong("song_id"),
                        resultSet.getString("status")))
                .optional()
                .orElse(null);
    }

    boolean revisionHasPublishableAssets(long revisionId) {
        return jdbcClient.sql("""
                SELECT count(*) FILTER (
                           WHERE a.type IN ('video', 'vocal', 'inst', 'krl')
                             AND a.state = 'READY'
                             AND EXISTS (
                                 SELECT 1 FROM asset_locations location
                                 WHERE location.asset_id = a.id AND location.enabled
                             )
                       ) = 4
                FROM assets a
                WHERE a.song_revision_id = :revisionId
                """)
                .param("revisionId", revisionId)
                .query(Boolean.class)
                .single();
    }

    void activateRevision(long songId, long revisionId) {
        jdbcClient.sql("""
                UPDATE song_revisions
                SET status = 'RETIRED'
                WHERE song_id = :songId AND status = 'PUBLISHED' AND id <> :revisionId
                """)
                .param("songId", songId)
                .param("revisionId", revisionId)
                .update();
        jdbcClient.sql("""
                UPDATE song_revisions
                SET status = 'PUBLISHED',
                    published_at = COALESCE(published_at, CURRENT_TIMESTAMP)
                WHERE id = :revisionId
                """)
                .param("revisionId", revisionId)
                .update();
        jdbcClient.sql("""
                UPDATE songs
                SET current_revision_id = :revisionId,
                    updated_at = CURRENT_TIMESTAMP
                WHERE id = :songId
                """)
                .param("songId", songId)
                .param("revisionId", revisionId)
                .update();
    }

    void setSongStatus(long songId, String status) {
        jdbcClient.sql("""
                UPDATE songs
                SET status = :status, updated_at = CURRENT_TIMESTAMP
                WHERE id = :songId
                """)
                .param("songId", songId)
                .param("status", status)
                .update();
    }

    private List<SongRevisionView.AssetView> findAssets(long revisionId) {
        return jdbcClient.sql("""
                SELECT id, type, version, mime_type, size, sha256, state
                FROM assets
                WHERE song_revision_id = :revisionId
                ORDER BY CASE type
                    WHEN 'video' THEN 1
                    WHEN 'vocal' THEN 2
                    WHEN 'inst' THEN 3
                    WHEN 'cover' THEN 4
                    WHEN 'krl' THEN 5
                    ELSE 99
                END
                """)
                .param("revisionId", revisionId)
                .query((resultSet, rowNumber) -> {
                    long assetId = resultSet.getLong("id");
                    return new SongRevisionView.AssetView(
                            Long.toString(assetId),
                            resultSet.getString("type"),
                            resultSet.getInt("version"),
                            resultSet.getString("mime_type"),
                            resultSet.getLong("size"),
                            resultSet.getString("sha256"),
                            resultSet.getString("state"),
                            findLocations(assetId));
                })
                .list();
    }

    private List<SongRevisionView.LocationView> findLocations(long assetId) {
        return jdbcClient.sql("""
                SELECT id, provider, uri, priority, enabled
                FROM asset_locations
                WHERE asset_id = :assetId
                ORDER BY priority, id
                """)
                .param("assetId", assetId)
                .query((resultSet, rowNumber) -> new SongRevisionView.LocationView(
                        Long.toString(resultSet.getLong("id")),
                        resultSet.getString("provider"),
                        resultSet.getString("uri"),
                        resultSet.getInt("priority"),
                        resultSet.getBoolean("enabled")))
                .list();
    }

    record SongState(long id, String status, Long currentRevisionId) {
    }

    record RevisionState(long id, long songId, String status) {
    }
}
