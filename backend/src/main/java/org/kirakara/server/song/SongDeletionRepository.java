package org.kirakara.server.song;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
class SongDeletionRepository {

    private final JdbcClient jdbcClient;

    SongDeletionRepository(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    Optional<SongDeletionState> find(long songId) {
        return jdbcClient.sql("""
                SELECT song_id, previous_status, state, requested_at,
                       purge_after, purged_at, attempt_count, last_error
                FROM song_deletion_requests
                WHERE song_id = :songId
                """)
                .param("songId", songId)
                .query((resultSet, rowNumber) -> new SongDeletionState(
                        resultSet.getLong("song_id"),
                        resultSet.getString("previous_status"),
                        resultSet.getString("state"),
                        resultSet.getTimestamp("requested_at").toInstant(),
                        resultSet.getTimestamp("purge_after").toInstant(),
                        instant(resultSet.getTimestamp("purged_at")),
                        resultSet.getInt("attempt_count"),
                        resultSet.getString("last_error")))
                .optional();
    }

    void schedule(
            long songId,
            long actorId,
            String previousStatus,
            Instant requestedAt,
            Instant purgeAfter) {
        jdbcClient.sql("""
                INSERT INTO song_deletion_requests (
                    song_id, requested_by, previous_status, state,
                    requested_at, purge_after
                ) VALUES (
                    :songId, :actorId, :previousStatus, 'PENDING',
                    :requestedAt, :purgeAfter
                )
                ON CONFLICT (song_id) DO UPDATE SET
                    requested_by = EXCLUDED.requested_by,
                    previous_status = EXCLUDED.previous_status,
                    state = 'PENDING',
                    requested_at = EXCLUDED.requested_at,
                    purge_after = EXCLUDED.purge_after,
                    processing_started_at = NULL,
                    purged_at = NULL,
                    attempt_count = 0,
                    last_error = NULL
                """)
                .param("songId", songId)
                .param("actorId", actorId)
                .param("previousStatus", previousStatus)
                .param("requestedAt", Timestamp.from(requestedAt))
                .param("purgeAfter", Timestamp.from(purgeAfter))
                .update();
    }

    boolean cancel(long songId, Instant now) {
        return jdbcClient.sql("""
                UPDATE song_deletion_requests
                SET state = 'CANCELLED',
                    processing_started_at = NULL,
                    last_error = NULL
                WHERE song_id = :songId
                  AND state = 'PENDING'
                  AND purge_after > :now
                """)
                .param("songId", songId)
                .param("now", Timestamp.from(now))
                .update() == 1;
    }

    List<Long> claimDue(int limit, Duration processingLease) {
        return jdbcClient.sql("""
                WITH due AS (
                    SELECT song_id
                    FROM song_deletion_requests
                    WHERE (
                        state IN ('PENDING', 'FAILED')
                        AND purge_after <= CURRENT_TIMESTAMP
                    ) OR (
                        state = 'PURGING'
                        AND processing_started_at < CURRENT_TIMESTAMP - CAST(:lease AS interval)
                    )
                    ORDER BY purge_after, song_id
                    FOR UPDATE SKIP LOCKED
                    LIMIT :limit
                )
                UPDATE song_deletion_requests deletion
                SET state = 'PURGING',
                    processing_started_at = CURRENT_TIMESTAMP,
                    attempt_count = attempt_count + 1,
                    last_error = NULL
                FROM due
                WHERE deletion.song_id = due.song_id
                RETURNING deletion.song_id
                """)
                .param("lease", interval(processingLease))
                .param("limit", limit)
                .query(Long.class)
                .list();
    }

    @Transactional
    void completePurge(long songId) {
        jdbcClient.sql("""
                UPDATE asset_locations location
                SET enabled = FALSE
                FROM assets asset, song_revisions revision
                WHERE location.asset_id = asset.id
                  AND asset.song_revision_id = revision.id
                  AND revision.song_id = :songId
                """)
                .param("songId", songId)
                .update();
        jdbcClient.sql("""
                UPDATE assets asset
                SET state = 'DISABLED'
                FROM song_revisions revision
                WHERE asset.song_revision_id = revision.id
                  AND revision.song_id = :songId
                """)
                .param("songId", songId)
                .update();
        jdbcClient.sql("UPDATE songs SET primary_artist_id = NULL WHERE id = :songId")
                .param("songId", songId)
                .update();
        jdbcClient.sql("DELETE FROM song_artists WHERE song_id = :songId")
                .param("songId", songId)
                .update();
        jdbcClient.sql("UPDATE song_credits SET entity_id = NULL WHERE song_id = :songId")
                .param("songId", songId)
                .update();
        jdbcClient.sql("""
                UPDATE song_deletion_requests
                SET state = 'PURGED',
                    processing_started_at = NULL,
                    purged_at = CURRENT_TIMESTAMP,
                    last_error = NULL
                WHERE song_id = :songId AND state = 'PURGING'
                """)
                .param("songId", songId)
                .update();
    }

    void fail(long songId, String error) {
        jdbcClient.sql("""
                UPDATE song_deletion_requests
                SET state = 'FAILED',
                    processing_started_at = NULL,
                    last_error = :error
                WHERE song_id = :songId AND state = 'PURGING'
                """)
                .param("songId", songId)
                .param("error", error)
                .update();
    }

    private static String interval(Duration duration) {
        long seconds = duration == null ? 0 : duration.toSeconds();
        return Math.max(seconds, 1) + " seconds";
    }

    private static Instant instant(Timestamp value) {
        return value == null ? null : value.toInstant();
    }

    record SongDeletionState(
            long songId,
            String previousStatus,
            String state,
            Instant requestedAt,
            Instant purgeAfter,
            Instant purgedAt,
            int attemptCount,
            String lastError) {
    }
}
