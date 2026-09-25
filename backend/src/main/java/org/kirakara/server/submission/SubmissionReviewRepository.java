package org.kirakara.server.submission;

import java.sql.Timestamp;
import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class SubmissionReviewRepository {

    private final JdbcClient jdbcClient;

    SubmissionReviewRepository(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    void assignReviewer(long submissionId, long reviewerId) {
        jdbcClient.sql("""
                UPDATE submissions
                SET status = 'REVIEWING',
                    reviewer_id = :reviewerId,
                    reviewer_message = NULL,
                    reviewed_at = NULL,
                    updated_at = CURRENT_TIMESTAMP
                WHERE id = :submissionId AND status = 'SUBMITTED'
                """)
                .param("submissionId", submissionId)
                .param("reviewerId", reviewerId)
                .update();
    }

    void updateReviewCore(
            long submissionId,
            String title,
            String artistLine,
            Long primaryArtistId,
            String coverColor,
            String reviewerMessage) {
        jdbcClient.sql("""
                UPDATE submissions
                SET title = :title,
                    artist_line = :artistLine,
                    primary_artist_id = :primaryArtistId,
                    cover_color = :coverColor,
                    reviewer_message = :reviewerMessage,
                    updated_at = CURRENT_TIMESTAMP
                WHERE id = :submissionId
                """)
                .param("submissionId", submissionId)
                .param("title", title)
                .param("artistLine", artistLine)
                .param("primaryArtistId", primaryArtistId)
                .param("coverColor", coverColor)
                .param("reviewerMessage", reviewerMessage)
                .update();
    }

    void reject(long submissionId, long reviewerId, String message) {
        jdbcClient.sql("""
                UPDATE submissions
                SET status = 'REJECTED',
                    reviewer_id = :reviewerId,
                    reviewer_message = :message,
                    reviewed_at = CURRENT_TIMESTAMP,
                    updated_at = CURRENT_TIMESTAMP
                WHERE id = :submissionId
                """)
                .param("submissionId", submissionId)
                .param("reviewerId", reviewerId)
                .param("message", message)
                .update();
    }

    void publishSubmission(
            long submissionId,
            long reviewerId,
            String message,
            long songId,
            Long revisionId) {
        jdbcClient.sql("""
                UPDATE submissions
                SET status = 'PUBLISHED',
                    reviewer_id = :reviewerId,
                    reviewer_message = :message,
                    result_song_id = :songId,
                    published_revision_id = :revisionId,
                    reviewed_at = CURRENT_TIMESTAMP,
                    updated_at = CURRENT_TIMESTAMP
                WHERE id = :submissionId
                """)
                .param("submissionId", submissionId)
                .param("reviewerId", reviewerId)
                .param("message", message)
                .param("songId", songId)
                .param("revisionId", revisionId)
                .update();
    }

    void insertAction(long submissionId, long reviewerId, String action, String message) {
        jdbcClient.sql("""
                INSERT INTO review_actions (submission_id, reviewer_id, action, message)
                VALUES (:submissionId, :reviewerId, :action, :message)
                """)
                .param("submissionId", submissionId)
                .param("reviewerId", reviewerId)
                .param("action", action)
                .param("message", message)
                .update();
    }

    List<ReviewActionView> findActions(long submissionId) {
        return jdbcClient.sql("""
                SELECT ra.id, ra.reviewer_id, u.display_name,
                       ra.action, ra.message, ra.created_at
                FROM review_actions ra
                JOIN app_users u ON u.id = ra.reviewer_id
                WHERE ra.submission_id = :submissionId
                ORDER BY ra.created_at, ra.id
                """)
                .param("submissionId", submissionId)
                .query((resultSet, rowNumber) -> {
                    Timestamp createdAt = resultSet.getTimestamp("created_at");
                    return new ReviewActionView(
                            Long.toString(resultSet.getLong("id")),
                            Long.toString(resultSet.getLong("reviewer_id")),
                            resultSet.getString("display_name"),
                            resultSet.getString("action"),
                            resultSet.getString("message"),
                            createdAt.toInstant());
                })
                .list();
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

    long createPublishedSong(SubmissionSummary submission) {
        long songId = jdbcClient.sql("""
                INSERT INTO songs (
                    title, artist_line, primary_artist_id, cover_color, status
                ) VALUES (
                    :title, :artistLine, :primaryArtistId, :coverColor, 'PUBLISHED'
                )
                RETURNING id
                """)
                .param("title", submission.title())
                .param("artistLine", submission.artistLine())
                .param("primaryArtistId", id(submission.primaryArtistId()))
                .param("coverColor", submission.coverColor())
                .query(Long.class)
                .single();
        jdbcClient.sql("INSERT INTO song_stats (song_id) VALUES (:songId)")
                .param("songId", songId)
                .update();
        return songId;
    }

    void updateSongCore(long songId, SubmissionSummary submission) {
        jdbcClient.sql("""
                UPDATE songs
                SET title = :title,
                    artist_line = :artistLine,
                    primary_artist_id = :primaryArtistId,
                    cover_color = :coverColor,
                    updated_at = CURRENT_TIMESTAMP
                WHERE id = :songId
                """)
                .param("songId", songId)
                .param("title", submission.title())
                .param("artistLine", submission.artistLine())
                .param("primaryArtistId", id(submission.primaryArtistId()))
                .param("coverColor", submission.coverColor())
                .update();
    }

    void replaceSongArtists(long songId, List<SubmissionDetail.ArtistRef> artists) {
        jdbcClient.sql("DELETE FROM song_artists WHERE song_id = :songId")
                .param("songId", songId)
                .update();
        for (int order = 0; order < artists.size(); order++) {
            SubmissionDetail.ArtistRef artist = artists.get(order);
            jdbcClient.sql("""
                    INSERT INTO song_artists (song_id, artist_id, role, display, sort_order)
                    VALUES (:songId, :artistId, :role, :display, :sortOrder)
                    """)
                    .param("songId", songId)
                    .param("artistId", Long.parseLong(artist.id()))
                    .param("role", artist.role())
                    .param("display", artist.display())
                    .param("sortOrder", order)
                    .update();
        }
    }

    void replaceSongCategories(long songId, List<SubmissionDetail.CategoryRef> categories) {
        jdbcClient.sql("DELETE FROM song_categories WHERE song_id = :songId")
                .param("songId", songId)
                .update();
        for (SubmissionDetail.CategoryRef category : categories) {
            jdbcClient.sql("""
                    INSERT INTO song_categories (song_id, category_id)
                    VALUES (:songId, :categoryId)
                    """)
                    .param("songId", songId)
                    .param("categoryId", Long.parseLong(category.id()))
                    .update();
        }
    }

    void replaceSongTags(long songId, List<Long> tagIds) {
        jdbcClient.sql("DELETE FROM song_tags WHERE song_id = :songId")
                .param("songId", songId)
                .update();
        for (int order = 0; order < tagIds.size(); order++) {
            jdbcClient.sql("""
                    INSERT INTO song_tags (song_id, tag_id, sort_order)
                    VALUES (:songId, :tagId, :sortOrder)
                    """)
                    .param("songId", songId)
                    .param("tagId", tagIds.get(order))
                    .param("sortOrder", order)
                    .update();
        }
    }

    void replaceSongSearchHints(long songId, List<String> hints) {
        jdbcClient.sql("DELETE FROM song_search_hints WHERE song_id = :songId")
                .param("songId", songId)
                .update();
        for (int order = 0; order < hints.size(); order++) {
            jdbcClient.sql("""
                    INSERT INTO song_search_hints (song_id, value, sort_order)
                    VALUES (:songId, :value, :sortOrder)
                    """)
                    .param("songId", songId)
                    .param("value", hints.get(order))
                    .param("sortOrder", order)
                    .update();
        }
    }

    long createMediaRevision(
            long songId,
            Long baseRevisionId,
            long submissionId,
            long actorId,
            String note) {
        int revisionNumber = jdbcClient.sql("""
                SELECT COALESCE(max(revision_number), 0) + 1
                FROM song_revisions
                WHERE song_id = :songId
                """)
                .param("songId", songId)
                .query(Integer.class)
                .single();
        long revisionId = jdbcClient.sql("""
                INSERT INTO song_revisions (
                    song_id, revision_number, status, note,
                    created_by, published_at, source_submission_id
                ) VALUES (
                    :songId, :revisionNumber, 'PUBLISHED', :note,
                    :actorId, CURRENT_TIMESTAMP, :submissionId
                )
                RETURNING id
                """)
                .param("songId", songId)
                .param("revisionNumber", revisionNumber)
                .param("note", note)
                .param("actorId", actorId)
                .param("submissionId", submissionId)
                .query(Long.class)
                .single();

        if (baseRevisionId != null) {
            jdbcClient.sql("""
                    INSERT INTO assets (
                        song_revision_id, type, version, mime_type,
                        size, sha256, state
                    )
                    SELECT :revisionId, old.type, old.version, old.mime_type,
                           old.size, old.sha256, old.state
                    FROM assets old
                    WHERE old.song_revision_id = :baseRevisionId
                      AND NOT EXISTS (
                          SELECT 1 FROM submission_files sf
                          WHERE sf.submission_id = :submissionId
                            AND sf.type = old.type
                            AND sf.state = 'READY'
                      )
                    """)
                    .param("revisionId", revisionId)
                    .param("baseRevisionId", baseRevisionId)
                    .param("submissionId", submissionId)
                    .update();
            jdbcClient.sql("""
                    INSERT INTO asset_locations (
                        asset_id, provider, uri, priority, enabled, upload_session_id
                    )
                    SELECT copied.id, location.provider, location.uri,
                           location.priority, location.enabled, location.upload_session_id
                    FROM assets copied
                    JOIN assets old
                      ON old.song_revision_id = :baseRevisionId
                     AND old.type = copied.type
                    JOIN asset_locations location ON location.asset_id = old.id
                    WHERE copied.song_revision_id = :revisionId
                      AND NOT EXISTS (
                          SELECT 1 FROM submission_files sf
                          WHERE sf.submission_id = :submissionId
                            AND sf.type = copied.type
                            AND sf.state = 'READY'
                      )
                    """)
                    .param("baseRevisionId", baseRevisionId)
                    .param("revisionId", revisionId)
                    .param("submissionId", submissionId)
                    .update();
        }

        jdbcClient.sql("""
                INSERT INTO assets (
                    song_revision_id, type, version, mime_type,
                    size, sha256, state
                )
                SELECT :revisionId,
                       sf.type,
                       COALESCE((
                           SELECT max(existing.version)
                           FROM assets existing
                           JOIN song_revisions revision
                             ON revision.id = existing.song_revision_id
                           WHERE revision.song_id = :songId
                             AND existing.type = sf.type
                       ), 0) + 1,
                       sf.mime_type, sf.size, sf.sha256, 'READY'
                FROM submission_files sf
                WHERE sf.submission_id = :submissionId
                  AND sf.state = 'READY'
                """)
                .param("revisionId", revisionId)
                .param("songId", songId)
                .param("submissionId", submissionId)
                .update();
        jdbcClient.sql("""
                INSERT INTO asset_locations (
                    asset_id, provider, uri, priority, enabled, upload_session_id
                )
                SELECT asset.id, sf.provider, sf.uri, 0, TRUE, sf.upload_session_id
                FROM submission_files sf
                JOIN assets asset
                  ON asset.song_revision_id = :revisionId
                 AND asset.type = sf.type
                WHERE sf.submission_id = :submissionId
                  AND sf.state = 'READY'
                """)
                .param("revisionId", revisionId)
                .param("submissionId", submissionId)
                .update();

        if (baseRevisionId != null) {
            jdbcClient.sql("""
                    UPDATE song_revisions
                    SET status = 'RETIRED'
                    WHERE id = :baseRevisionId
                    """)
                    .param("baseRevisionId", baseRevisionId)
                    .update();
        }
        jdbcClient.sql("""
                UPDATE songs
                SET current_revision_id = :revisionId,
                    updated_at = CURRENT_TIMESTAMP
                WHERE id = :songId
                """)
                .param("revisionId", revisionId)
                .param("songId", songId)
                .update();
        return revisionId;
    }

    boolean revisionHasPublishableAssets(long revisionId) {
        return jdbcClient.sql("""
                SELECT count(*) FILTER (
                           WHERE asset.type IN ('video', 'vocal', 'inst', 'krl')
                             AND asset.state = 'READY'
                             AND EXISTS (
                                 SELECT 1
                                 FROM asset_locations location
                                 WHERE location.asset_id = asset.id
                                   AND location.enabled
                             )
                       ) = 4
                FROM assets asset
                WHERE asset.song_revision_id = :revisionId
                """)
                .param("revisionId", revisionId)
                .query(Boolean.class)
                .single();
    }

    private static Long id(String value) {
        return value == null ? null : Long.parseLong(value);
    }

    record SongState(long id, String status, Long currentRevisionId) {
    }
}
