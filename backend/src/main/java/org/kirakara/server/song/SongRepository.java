package org.kirakara.server.song;

import java.util.List;
import java.util.Optional;
import org.kirakara.server.common.api.PageResponse;
import org.kirakara.server.common.text.SearchNormalizer;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class SongRepository {

    private final JdbcClient jdbcClient;

    public SongRepository(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    public PageResponse<SongSummary> findPage(
            String query,
            String status,
            Long categoryId,
            int page,
            int pageSize) {
        boolean searching = query != null && !query.isBlank();
        boolean filteringStatus = status != null && !status.isBlank();
        StringBuilder where = new StringBuilder(" WHERE 1 = 1\n");
        if (searching) {
            where.append("""
                     AND (
                         lower(s.title) LIKE :pattern ESCAPE '\\'
                         OR lower(s.artist_line) LIKE :pattern ESCAPE '\\'
                     )
                    """);
        }
        if (filteringStatus) {
            where.append(" AND s.status = :status");
        }
        if (categoryId != null) {
            where.append("""
                     AND EXISTS (
                         SELECT 1 FROM song_categories sc
                         WHERE sc.song_id = s.id AND sc.category_id = :categoryId
                     )
                    """);
        }

        JdbcClient.StatementSpec count = jdbcClient.sql("SELECT count(*) FROM songs s" + where);
        JdbcClient.StatementSpec rows = jdbcClient.sql("""
                SELECT s.id, s.title, s.artist_line, s.primary_artist_id,
                       s.cover_color, s.status, COALESCE(ss.play_count, 0) AS play_count,
                       deletion.state AS deletion_state,
                       deletion.requested_at AS deletion_requested_at,
                       deletion.purge_after AS deletion_purge_after,
                       deletion.purged_at AS deletion_purged_at,
                       deletion.attempt_count AS deletion_attempt_count,
                       deletion.last_error AS deletion_last_error
                FROM songs s
                LEFT JOIN song_stats ss ON ss.song_id = s.id
                LEFT JOIN song_deletion_requests deletion
                  ON deletion.song_id = s.id AND deletion.state <> 'CANCELLED'
                """ + where + """
                ORDER BY s.id DESC
                LIMIT :limit OFFSET :offset
                """);
        if (searching) {
            String pattern = SearchNormalizer.containsPattern(query);
            count = count.param("pattern", pattern);
            rows = rows.param("pattern", pattern);
        }
        if (filteringStatus) {
            count = count.param("status", status);
            rows = rows.param("status", status);
        }
        if (categoryId != null) {
            count = count.param("categoryId", categoryId);
            rows = rows.param("categoryId", categoryId);
        }

        long total = count.query(Long.class).single();
        List<SongSummary> items = rows
                .param("limit", pageSize)
                .param("offset", (long) (page - 1) * pageSize)
                .query((resultSet, rowNumber) -> toSummary(resultSet))
                .list();
        return new PageResponse<>(items, page, pageSize, total);
    }

    public Optional<SongDetail> findById(long id) {
        Optional<BaseSong> song = jdbcClient.sql("""
                SELECT s.id, s.title, s.artist_line, s.primary_artist_id,
                       s.cover_color, s.status, s.current_revision_id,
                       COALESCE(ss.play_count, 0) AS play_count,
                       deletion.state AS deletion_state,
                       deletion.requested_at AS deletion_requested_at,
                       deletion.purge_after AS deletion_purge_after,
                       deletion.purged_at AS deletion_purged_at,
                       deletion.attempt_count AS deletion_attempt_count,
                       deletion.last_error AS deletion_last_error
                FROM songs s
                LEFT JOIN song_stats ss ON ss.song_id = s.id
                LEFT JOIN song_deletion_requests deletion
                  ON deletion.song_id = s.id AND deletion.state <> 'CANCELLED'
                WHERE s.id = :id
                """)
                .param("id", id)
                .query((resultSet, rowNumber) -> new BaseSong(
                        resultSet.getLong("id"),
                        resultSet.getString("title"),
                        resultSet.getString("artist_line"),
                        resultSet.getObject("primary_artist_id", Long.class),
                        resultSet.getString("cover_color"),
                        resultSet.getString("status"),
                        resultSet.getObject("current_revision_id", Long.class),
                        resultSet.getLong("play_count"),
                        deletion(resultSet)))
                .optional();
        if (song.isEmpty()) {
            return Optional.empty();
        }

        BaseSong base = song.get();
        List<SongDetail.ArtistRef> artistRefs = jdbcClient.sql("""
                SELECT artist_id, role, display, sort_order
                FROM song_artists
                WHERE song_id = :songId
                ORDER BY sort_order
                """)
                .param("songId", id)
                .query((resultSet, rowNumber) -> new SongDetail.ArtistRef(
                        Long.toString(resultSet.getLong("artist_id")),
                        resultSet.getString("role"),
                        resultSet.getBoolean("display"),
                        resultSet.getInt("sort_order")))
                .list();
        List<SongDetail.Credit> credits = jdbcClient.sql("""
                SELECT name, role, entity_id, display, sort_order
                FROM song_credits
                WHERE song_id = :songId
                ORDER BY sort_order
                """)
                .param("songId", id)
                .query((resultSet, rowNumber) -> {
                    Long entityId = resultSet.getObject("entity_id", Long.class);
                    return new SongDetail.Credit(
                            resultSet.getString("name"),
                            resultSet.getString("role"),
                            entityId == null ? null : entityId.toString(),
                            resultSet.getBoolean("display"),
                            resultSet.getInt("sort_order"));
                })
                .list();
        List<String> categoryIds = idList("""
                SELECT category_id AS value
                FROM song_categories
                WHERE song_id = :songId
                ORDER BY category_id
                """, id);
        List<String> workIds = stringList("""
                SELECT value
                FROM song_work_ids
                WHERE song_id = :songId
                ORDER BY sort_order
                """, id);
        List<String> tags = stringList("""
                SELECT t.name AS value
                FROM song_tags st
                JOIN tags t ON t.id = st.tag_id
                WHERE st.song_id = :songId
                ORDER BY st.sort_order
                """, id);
        List<String> searchHints = stringList("""
                SELECT value
                FROM song_search_hints
                WHERE song_id = :songId
                ORDER BY sort_order
                """, id);
        List<SongDetail.Asset> assets = base.currentRevisionId() == null
                ? List.of()
                : findAssets(base.currentRevisionId());

        return Optional.of(new SongDetail(
                Long.toString(base.id()),
                base.title(),
                base.artistLine(),
                idString(base.primaryArtistId()),
                base.coverColor(),
                base.status(),
                idString(base.currentRevisionId()),
                base.playCount(),
                base.deletion(),
                artistRefs,
                credits,
                categoryIds,
                workIds,
                tags,
                searchHints,
                assets));
    }

    private List<SongDetail.Asset> findAssets(long revisionId) {
        return jdbcClient.sql("""
                SELECT a.id, a.type, preferred.uri, a.version, a.mime_type,
                       a.size, a.sha256, a.state
                FROM assets a
                LEFT JOIN LATERAL (
                    SELECT al.uri
                    FROM asset_locations al
                    WHERE al.asset_id = a.id AND al.enabled
                    ORDER BY al.priority, al.id
                    LIMIT 1
                ) preferred ON TRUE
                WHERE a.song_revision_id = :revisionId
                ORDER BY CASE a.type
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
                    String sha256 = resultSet.getString("sha256");
                    return new SongDetail.Asset(
                            Long.toString(resultSet.getLong("id")),
                            resultSet.getString("type"),
                            resultSet.getString("uri"),
                            resultSet.getInt("version"),
                            resultSet.getString("mime_type"),
                            resultSet.getLong("size"),
                            sha256 == null ? null : "sha256:" + sha256,
                            resultSet.getString("state"));
                })
                .list();
    }

    private List<String> idList(String sql, long songId) {
        return jdbcClient.sql(sql)
                .param("songId", songId)
                .query((resultSet, rowNumber) -> Long.toString(resultSet.getLong("value")))
                .list();
    }

    private List<String> stringList(String sql, long songId) {
        return jdbcClient.sql(sql)
                .param("songId", songId)
                .query(String.class)
                .list();
    }

    private static SongSummary toSummary(java.sql.ResultSet resultSet) throws java.sql.SQLException {
        Long primaryArtistId = resultSet.getObject("primary_artist_id", Long.class);
        return new SongSummary(
                Long.toString(resultSet.getLong("id")),
                resultSet.getString("title"),
                resultSet.getString("artist_line"),
                idString(primaryArtistId),
                resultSet.getString("cover_color"),
                resultSet.getString("status"),
                resultSet.getLong("play_count"),
                deletion(resultSet));
    }

    private static SongDeletionView deletion(java.sql.ResultSet resultSet)
            throws java.sql.SQLException {
        String state = resultSet.getString("deletion_state");
        if (state == null) {
            return null;
        }
        var requestedAt = resultSet.getTimestamp("deletion_requested_at");
        var purgeAfter = resultSet.getTimestamp("deletion_purge_after");
        var purgedAt = resultSet.getTimestamp("deletion_purged_at");
        return new SongDeletionView(
                state,
                requestedAt.toInstant(),
                purgeAfter.toInstant(),
                purgedAt == null ? null : purgedAt.toInstant(),
                resultSet.getInt("deletion_attempt_count"),
                resultSet.getString("deletion_last_error"));
    }

    private static String idString(Long value) {
        return value == null ? null : value.toString();
    }

    private record BaseSong(
            long id,
            String title,
            String artistLine,
            Long primaryArtistId,
            String coverColor,
            String status,
            Long currentRevisionId,
            long playCount,
            SongDeletionView deletion) {
    }
}
