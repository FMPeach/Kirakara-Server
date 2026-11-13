package org.kirakara.server.submission;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.kirakara.server.common.api.PageResponse;
import org.kirakara.server.common.text.SearchNormalizer;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class SubmissionRepository {

    private static final String SUMMARY_COLUMNS = """
            s.id, s.submitter_id, u.display_name AS submitter_name,
            s.target_song_id, s.type, s.title, s.artist_line,
            s.primary_artist_id, s.cover_color, s.status,
            s.submitter_message, s.reviewer_message,
            s.reviewer_id, reviewer.display_name AS reviewer_name,
            s.result_song_id, s.published_revision_id,
            s.created_at, s.updated_at, s.submitted_at, s.reviewed_at
            """;

    private final JdbcClient jdbcClient;

    public SubmissionRepository(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    public long createDraft(long submitterId, SubmissionType type, Long targetSongId) {
        return jdbcClient.sql("""
                INSERT INTO submissions (submitter_id, target_song_id, type)
                VALUES (:submitterId, :targetSongId, :type)
                RETURNING id
                """)
                .param("submitterId", submitterId)
                .param("targetSongId", targetSongId)
                .param("type", type.name())
                .query(Long.class)
                .single();
    }

    public boolean lockTargetSong(long songId) {
        return jdbcClient.sql("""
                SELECT id FROM songs
                WHERE id = :songId AND status <> 'DELETED'
                FOR UPDATE
                """)
                .param("songId", songId)
                .query(Long.class)
                .optional()
                .isPresent();
    }

    public Optional<SubmissionSummary> findOpenSongUpdate(long submitterId, long songId) {
        return jdbcClient.sql("""
                SELECT
                """ + SUMMARY_COLUMNS + """
                FROM submissions s
                JOIN app_users u ON u.id = s.submitter_id
                LEFT JOIN app_users reviewer ON reviewer.id = s.reviewer_id
                WHERE s.submitter_id = :submitterId
                  AND s.target_song_id = :songId
                  AND s.type = 'UPDATE_SONG'
                  AND s.status IN ('DRAFT', 'SUBMITTED', 'REVIEWING', 'REJECTED')
                  AND s.deleted_at IS NULL
                ORDER BY s.id DESC
                LIMIT 1
                """)
                .param("submitterId", submitterId)
                .param("songId", songId)
                .query((resultSet, rowNumber) -> mapSummary(resultSet))
                .optional();
    }

    public void seedFromSong(long submissionId, long songId) {
        jdbcClient.sql("""
                UPDATE submissions submission
                SET title = song.title,
                    artist_line = song.artist_line,
                    primary_artist_id = song.primary_artist_id,
                    cover_color = song.cover_color,
                    updated_at = CURRENT_TIMESTAMP
                FROM songs song
                WHERE submission.id = :submissionId
                  AND song.id = :songId
                """)
                .param("submissionId", submissionId)
                .param("songId", songId)
                .update();
        jdbcClient.sql("""
                INSERT INTO submission_artists (
                    submission_id, artist_id, role, display, sort_order,
                    match_source, match_score
                )
                SELECT :submissionId, artist_id, role, display, sort_order,
                       'USER', NULL
                FROM song_artists
                WHERE song_id = :songId
                ORDER BY sort_order
                """)
                .param("submissionId", submissionId)
                .param("songId", songId)
                .update();
        jdbcClient.sql("""
                INSERT INTO submission_categories (submission_id, category_id)
                SELECT :submissionId, category_id
                FROM song_categories
                WHERE song_id = :songId
                """)
                .param("submissionId", submissionId)
                .param("songId", songId)
                .update();
        jdbcClient.sql("""
                INSERT INTO submission_tags (
                    submission_id, tag_id, submitted_text, resolution, sort_order
                )
                SELECT :submissionId, st.tag_id, t.name, 'MATCHED', st.sort_order
                FROM song_tags st
                JOIN tags t ON t.id = st.tag_id
                WHERE st.song_id = :songId
                ORDER BY st.sort_order
                """)
                .param("submissionId", submissionId)
                .param("songId", songId)
                .update();
        jdbcClient.sql("""
                INSERT INTO submission_search_hints (submission_id, value, sort_order)
                SELECT :submissionId, value, sort_order
                FROM song_search_hints
                WHERE song_id = :songId
                ORDER BY sort_order
                """)
                .param("submissionId", submissionId)
                .param("songId", songId)
                .update();
    }

    public PageResponse<SubmissionSummary> findPage(
            long submitterId,
            String query,
            SubmissionType type,
            SubmissionStatus status,
            int page,
            int pageSize) {
        boolean searching = query != null && !query.isBlank();
        StringBuilder where = new StringBuilder(
                " WHERE s.submitter_id = :submitterId AND s.deleted_at IS NULL\n");
        if (searching) {
            where.append("""
                     AND (
                         lower(s.title) LIKE :pattern ESCAPE '\\'
                         OR lower(s.artist_line) LIKE :pattern ESCAPE '\\'
                     )
                    """);
        }
        if (type != null) {
            where.append(" AND s.type = :type\n");
        }
        if (status != null) {
            where.append(" AND s.status = :status\n");
        }

        JdbcClient.StatementSpec count = jdbcClient.sql(
                "SELECT count(*) FROM submissions s" + where)
                .param("submitterId", submitterId);
        JdbcClient.StatementSpec rows = jdbcClient.sql("""
                SELECT
                """ + SUMMARY_COLUMNS + """
                FROM submissions s
                JOIN app_users u ON u.id = s.submitter_id
                LEFT JOIN app_users reviewer ON reviewer.id = s.reviewer_id
                """ + where + """
                ORDER BY s.updated_at DESC, s.id DESC
                LIMIT :limit OFFSET :offset
                """)
                .param("submitterId", submitterId);
        if (searching) {
            String pattern = SearchNormalizer.containsPattern(query);
            count = count.param("pattern", pattern);
            rows = rows.param("pattern", pattern);
        }
        if (type != null) {
            count = count.param("type", type.name());
            rows = rows.param("type", type.name());
        }
        if (status != null) {
            count = count.param("status", status.name());
            rows = rows.param("status", status.name());
        }

        long total = count.query(Long.class).single();
        List<SubmissionSummary> items = rows
                .param("limit", pageSize)
                .param("offset", (long) (page - 1) * pageSize)
                .query((resultSet, rowNumber) -> mapSummary(resultSet))
                .list();
        return new PageResponse<>(items, page, pageSize, total);
    }

    public Optional<SubmissionSummary> findSummary(long id) {
        return findSummary(id, false);
    }

    public Optional<SubmissionSummary> lockSummary(long id) {
        return findSummary(id, true);
    }

    private Optional<SubmissionSummary> findSummary(long id, boolean lock) {
        String suffix = lock ? " FOR UPDATE OF s" : "";
        return jdbcClient.sql("""
                SELECT
                """ + SUMMARY_COLUMNS + """
                FROM submissions s
                JOIN app_users u ON u.id = s.submitter_id
                LEFT JOIN app_users reviewer ON reviewer.id = s.reviewer_id
                WHERE s.id = :id AND s.deleted_at IS NULL
                """ + suffix)
                .param("id", id)
                .query((resultSet, rowNumber) -> mapSummary(resultSet))
                .optional();
    }

    public void markDeleted(long id) {
        jdbcClient.sql("""
                UPDATE submissions
                SET deleted_at = CURRENT_TIMESTAMP,
                    updated_at = CURRENT_TIMESTAMP
                WHERE id = :id AND deleted_at IS NULL
                """)
                .param("id", id)
                .update();
    }

    public void markDraft(long id) {
        jdbcClient.sql("""
                UPDATE submissions
                SET status = 'DRAFT',
                    reviewer_id = NULL,
                    submitted_at = NULL,
                    reviewed_at = NULL,
                    updated_at = CURRENT_TIMESTAMP
                WHERE id = :id AND status = 'REJECTED' AND deleted_at IS NULL
                """)
                .param("id", id)
                .update();
        jdbcClient.sql("""
                UPDATE submission_artists
                SET match_source = 'USER', match_score = NULL
                WHERE submission_id = :id AND match_source = 'REVIEWER'
                """)
                .param("id", id)
                .update();
        jdbcClient.sql("""
                DELETE FROM submission_tags st
                USING tags t
                WHERE st.submission_id = :id
                  AND st.tag_id = t.id
                  AND (st.resolution IN ('REJECTED', 'MERGED')
                       OR t.status NOT IN ('ACTIVE', 'PENDING'))
                """)
                .param("id", id)
                .update();
        jdbcClient.sql("""
                UPDATE submission_tags st
                SET resolution = 'MATCHED'
                FROM tags t
                WHERE st.submission_id = :id
                  AND st.tag_id = t.id
                  AND st.resolution = 'NEW_PENDING'
                  AND t.status = 'ACTIVE'
                """)
                .param("id", id)
                .update();
    }

    public List<SubmissionDetail.ArtistRef> findArtists(long submissionId) {
        return jdbcClient.sql("""
                SELECT sa.artist_id, a.name, a.status, sa.role, sa.display, sa.sort_order,
                       sa.match_source, sa.match_score
                FROM submission_artists sa
                JOIN artists a ON a.id = sa.artist_id
                WHERE sa.submission_id = :submissionId
                ORDER BY sa.sort_order
                """)
                .param("submissionId", submissionId)
                .query((resultSet, rowNumber) -> new SubmissionDetail.ArtistRef(
                        Long.toString(resultSet.getLong("artist_id")),
                        resultSet.getString("name"),
                        resultSet.getString("status"),
                        resultSet.getString("role"),
                        resultSet.getBoolean("display"),
                        resultSet.getInt("sort_order"),
                        resultSet.getString("match_source"),
                        resultSet.getBigDecimal("match_score")))
                .list();
    }

    public List<SubmissionDetail.CategoryRef> findCategories(long submissionId) {
        return jdbcClient.sql("""
                SELECT c.id, c.name, c.status
                FROM submission_categories sc
                JOIN categories c ON c.id = sc.category_id
                WHERE sc.submission_id = :submissionId
                ORDER BY c.sort_order, c.id
                """)
                .param("submissionId", submissionId)
                .query((resultSet, rowNumber) -> new SubmissionDetail.CategoryRef(
                        Long.toString(resultSet.getLong("id")),
                        resultSet.getString("name"),
                        resultSet.getString("status")))
                .list();
    }

    public List<SubmissionDetail.TagRef> findTags(long submissionId) {
        return jdbcClient.sql("""
                SELECT t.id, t.name, t.status, st.submitted_text,
                       st.resolution, st.sort_order
                FROM submission_tags st
                JOIN tags t ON t.id = st.tag_id
                WHERE st.submission_id = :submissionId
                ORDER BY st.sort_order
                """)
                .param("submissionId", submissionId)
                .query((resultSet, rowNumber) -> new SubmissionDetail.TagRef(
                        Long.toString(resultSet.getLong("id")),
                        resultSet.getString("name"),
                        resultSet.getString("status"),
                        resultSet.getString("submitted_text"),
                        resultSet.getString("resolution"),
                        resultSet.getInt("sort_order")))
                .list();
    }

    public List<String> findSearchHints(long submissionId) {
        return jdbcClient.sql("""
                SELECT value
                FROM submission_search_hints
                WHERE submission_id = :submissionId
                ORDER BY sort_order
                """)
                .param("submissionId", submissionId)
                .query(String.class)
                .list();
    }

    public List<SubmissionDetail.FileRef> findFiles(long submissionId) {
        return jdbcClient.sql("""
                SELECT id, type, provider, uri, original_filename,
                       mime_type, size, sha256, state
                FROM submission_files
                WHERE submission_id = :submissionId
                ORDER BY type, id
                """)
                .param("submissionId", submissionId)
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
                .list();
    }

    public void updateCore(
            long id,
            String title,
            String artistLine,
            Long primaryArtistId,
            String coverColor,
            String submitterMessage) {
        jdbcClient.sql("""
                UPDATE submissions
                SET title = :title,
                    artist_line = :artistLine,
                    primary_artist_id = :primaryArtistId,
                    cover_color = :coverColor,
                    submitter_message = :submitterMessage,
                    updated_at = CURRENT_TIMESTAMP
                WHERE id = :id
                """)
                .param("id", id)
                .param("title", title)
                .param("artistLine", artistLine)
                .param("primaryArtistId", primaryArtistId)
                .param("coverColor", coverColor)
                .param("submitterMessage", submitterMessage)
                .update();
    }

    public void replaceArtists(long submissionId, List<ArtistRow> artists) {
        jdbcClient.sql("DELETE FROM submission_artists WHERE submission_id = :submissionId")
                .param("submissionId", submissionId)
                .update();
        for (int index = 0; index < artists.size(); index++) {
            ArtistRow artist = artists.get(index);
            jdbcClient.sql("""
                    INSERT INTO submission_artists (
                        submission_id, artist_id, role, display, sort_order,
                        match_source, match_score
                    ) VALUES (
                        :submissionId, :artistId, :role, :display, :sortOrder,
                        :matchSource, :matchScore
                    )
                    """)
                    .param("submissionId", submissionId)
                    .param("artistId", artist.artistId())
                    .param("role", artist.role())
                    .param("display", artist.display())
                    .param("sortOrder", index)
                    .param("matchSource", artist.matchSource().name())
                    .param("matchScore", artist.matchScore())
                    .update();
        }
    }

    public void replaceCategories(long submissionId, List<Long> categoryIds) {
        jdbcClient.sql("DELETE FROM submission_categories WHERE submission_id = :submissionId")
                .param("submissionId", submissionId)
                .update();
        for (long categoryId : categoryIds) {
            jdbcClient.sql("""
                    INSERT INTO submission_categories (submission_id, category_id)
                    VALUES (:submissionId, :categoryId)
                    """)
                    .param("submissionId", submissionId)
                    .param("categoryId", categoryId)
                    .update();
        }
    }

    public void replaceTags(long submissionId, List<TagRow> tags) {
        jdbcClient.sql("DELETE FROM submission_tags WHERE submission_id = :submissionId")
                .param("submissionId", submissionId)
                .update();
        for (int index = 0; index < tags.size(); index++) {
            TagRow tag = tags.get(index);
            jdbcClient.sql("""
                    INSERT INTO submission_tags (
                        submission_id, tag_id, submitted_text, resolution, sort_order
                    ) VALUES (
                        :submissionId, :tagId, :submittedText, :resolution, :sortOrder
                    )
                    """)
                    .param("submissionId", submissionId)
                    .param("tagId", tag.tagId())
                    .param("submittedText", tag.submittedText())
                    .param("resolution", tag.resolution().name())
                    .param("sortOrder", index)
                    .update();
        }
    }

    public void replaceSearchHints(long submissionId, List<String> hints) {
        jdbcClient.sql("DELETE FROM submission_search_hints WHERE submission_id = :submissionId")
                .param("submissionId", submissionId)
                .update();
        for (int index = 0; index < hints.size(); index++) {
            jdbcClient.sql("""
                    INSERT INTO submission_search_hints (submission_id, value, sort_order)
                    VALUES (:submissionId, :value, :sortOrder)
                    """)
                    .param("submissionId", submissionId)
                    .param("value", hints.get(index))
                    .param("sortOrder", index)
                    .update();
        }
    }

    public void updatePrimaryArtist(long id, Long artistId) {
        jdbcClient.sql("""
                UPDATE submissions
                SET primary_artist_id = :artistId,
                    updated_at = CURRENT_TIMESTAMP
                WHERE id = :id
                """)
                .param("id", id)
                .param("artistId", artistId)
                .update();
    }

    public void markSubmitted(long id) {
        jdbcClient.sql("""
                UPDATE submissions
                SET status = 'SUBMITTED',
                    submitted_at = CURRENT_TIMESTAMP,
                    updated_at = CURRENT_TIMESTAMP
                WHERE id = :id
                """)
                .param("id", id)
                .update();
    }

    public PageResponse<SubmissionSummary> findReviewPage(
            String query,
            SubmissionType type,
            SubmissionStatus status,
            int page,
            int pageSize) {
        boolean searching = query != null && !query.isBlank();
        StringBuilder where = new StringBuilder(" WHERE s.deleted_at IS NULL\n");
        if (searching) {
            where.append("""
                     AND (
                         lower(s.title) LIKE :pattern ESCAPE '\\'
                         OR lower(s.artist_line) LIKE :pattern ESCAPE '\\'
                         OR lower(u.display_name) LIKE :pattern ESCAPE '\\'
                     )
                    """);
        }
        if (type != null) {
            where.append(" AND s.type = :type\n");
        }
        if (status != null) {
            where.append(" AND s.status = :status\n");
        } else {
            where.append(" AND s.status IN ('SUBMITTED', 'REVIEWING')\n");
        }

        String from = """
                FROM submissions s
                JOIN app_users u ON u.id = s.submitter_id
                LEFT JOIN app_users reviewer ON reviewer.id = s.reviewer_id
                """;
        JdbcClient.StatementSpec count = jdbcClient.sql("SELECT count(*)\n" + from + where);
        JdbcClient.StatementSpec rows = jdbcClient.sql("""
                SELECT
                """ + SUMMARY_COLUMNS + from + where + """
                ORDER BY
                    CASE s.status WHEN 'SUBMITTED' THEN 0 ELSE 1 END,
                    s.submitted_at DESC NULLS LAST, s.id DESC
                LIMIT :limit OFFSET :offset
                """);
        if (searching) {
            String pattern = SearchNormalizer.containsPattern(query);
            count = count.param("pattern", pattern);
            rows = rows.param("pattern", pattern);
        }
        if (type != null) {
            count = count.param("type", type.name());
            rows = rows.param("type", type.name());
        }
        if (status != null) {
            count = count.param("status", status.name());
            rows = rows.param("status", status.name());
        }
        long total = count.query(Long.class).single();
        List<SubmissionSummary> items = rows
                .param("limit", pageSize)
                .param("offset", (long) (page - 1) * pageSize)
                .query((resultSet, rowNumber) -> mapSummary(resultSet))
                .list();
        return new PageResponse<>(items, page, pageSize, total);
    }

    private static SubmissionSummary mapSummary(ResultSet resultSet) throws SQLException {
        Long targetSongId = resultSet.getObject("target_song_id", Long.class);
        Long primaryArtistId = resultSet.getObject("primary_artist_id", Long.class);
        Long reviewerId = resultSet.getObject("reviewer_id", Long.class);
        Long resultSongId = resultSet.getObject("result_song_id", Long.class);
        Long publishedRevisionId = resultSet.getObject("published_revision_id", Long.class);
        return new SubmissionSummary(
                Long.toString(resultSet.getLong("id")),
                Long.toString(resultSet.getLong("submitter_id")),
                resultSet.getString("submitter_name"),
                targetSongId == null ? null : targetSongId.toString(),
                resultSet.getString("type"),
                resultSet.getString("title"),
                resultSet.getString("artist_line"),
                primaryArtistId == null ? null : primaryArtistId.toString(),
                resultSet.getString("cover_color"),
                resultSet.getString("status"),
                resultSet.getString("submitter_message"),
                resultSet.getString("reviewer_message"),
                reviewerId == null ? null : reviewerId.toString(),
                resultSet.getString("reviewer_name"),
                resultSongId == null ? null : resultSongId.toString(),
                publishedRevisionId == null ? null : publishedRevisionId.toString(),
                instant(resultSet, "created_at"),
                instant(resultSet, "updated_at"),
                instant(resultSet, "submitted_at"),
                instant(resultSet, "reviewed_at"));
    }

    private static Instant instant(ResultSet resultSet, String column) throws SQLException {
        Timestamp timestamp = resultSet.getTimestamp(column);
        return timestamp == null ? null : timestamp.toInstant();
    }

    public record ArtistRow(
            long artistId,
            String role,
            boolean display,
            SubmissionMatchSource matchSource,
            BigDecimal matchScore) {
    }

    public record TagRow(
            long tagId,
            String submittedText,
            SubmissionTagResolution resolution) {
    }
}
