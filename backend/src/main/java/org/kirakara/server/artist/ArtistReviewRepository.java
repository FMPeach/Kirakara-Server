package org.kirakara.server.artist;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import org.kirakara.server.common.api.PageResponse;
import org.kirakara.server.common.text.SearchNormalizer;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class ArtistReviewRepository {

    private static final String SELECT_COLUMNS = """
            SELECT ar.id, ar.artist_id, a.name, a.type, a.note,
                   a.status AS artist_status, ar.status,
                   ar.submitter_id, submitter.display_name AS submitter_name,
                   ar.reviewer_id, reviewer.display_name AS reviewer_name,
                   ar.reviewer_message, ar.created_at, ar.reviewed_at
            FROM artist_review_requests ar
            JOIN artists a ON a.id = ar.artist_id
            JOIN app_users submitter ON submitter.id = ar.submitter_id
            LEFT JOIN app_users reviewer ON reviewer.id = ar.reviewer_id
            """;

    private final JdbcClient jdbcClient;

    public ArtistReviewRepository(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    public void create(long artistId, long submitterId) {
        jdbcClient.sql("""
                INSERT INTO artist_review_requests (artist_id, submitter_id)
                VALUES (:artistId, :submitterId)
                """)
                .param("artistId", artistId)
                .param("submitterId", submitterId)
                .update();
    }

    public boolean existsByArtistId(long artistId) {
        return jdbcClient.sql("""
                SELECT EXISTS (
                    SELECT 1 FROM artist_review_requests WHERE artist_id = :artistId
                )
                """)
                .param("artistId", artistId)
                .query(Boolean.class)
                .single();
    }

    public PageResponse<ArtistReviewSummary> findPage(
            String query, ArtistReviewStatus status, int page, int pageSize) {
        boolean searching = query != null && !query.isBlank();
        StringBuilder where = new StringBuilder(" WHERE ar.status = :status\n");
        if (searching) {
            where.append("""
                    AND (
                        a.normalized_name LIKE :pattern ESCAPE '\\'
                        OR lower(submitter.display_name) LIKE :rawPattern ESCAPE '\\'
                    )
                    """);
        }
        JdbcClient.StatementSpec count = jdbcClient.sql("""
                SELECT count(*)
                FROM artist_review_requests ar
                JOIN artists a ON a.id = ar.artist_id
                JOIN app_users submitter ON submitter.id = ar.submitter_id
                """ + where).param("status", status.name());
        JdbcClient.StatementSpec rows = jdbcClient.sql(SELECT_COLUMNS + where + """
                ORDER BY ar.created_at DESC, ar.id DESC
                LIMIT :limit OFFSET :offset
                """).param("status", status.name());
        if (searching) {
            count = count
                    .param("pattern", SearchNormalizer.containsPattern(query))
                    .param("rawPattern", rawContainsPattern(query));
            rows = rows
                    .param("pattern", SearchNormalizer.containsPattern(query))
                    .param("rawPattern", rawContainsPattern(query));
        }
        long total = count.query(Long.class).single();
        List<ArtistReviewSummary> items = rows
                .param("limit", pageSize)
                .param("offset", (long) (page - 1) * pageSize)
                .query(ArtistReviewRepository::map)
                .list();
        return new PageResponse<>(items, page, pageSize, total);
    }

    public Optional<ArtistReviewSummary> findById(long id) {
        return jdbcClient.sql(SELECT_COLUMNS + " WHERE ar.id = :id")
                .param("id", id)
                .query(ArtistReviewRepository::map)
                .optional();
    }

    public Optional<ArtistReviewSummary> lockById(long id) {
        return jdbcClient.sql(SELECT_COLUMNS + " WHERE ar.id = :id FOR UPDATE OF ar, a")
                .param("id", id)
                .query(ArtistReviewRepository::map)
                .optional();
    }

    public void decide(
            long id,
            ArtistReviewStatus status,
            long reviewerId,
            String reviewerMessage) {
        jdbcClient.sql("""
                UPDATE artist_review_requests
                SET status = :status,
                    reviewer_id = :reviewerId,
                    reviewer_message = :reviewerMessage,
                    reviewed_at = CURRENT_TIMESTAMP,
                    updated_at = CURRENT_TIMESTAMP
                WHERE id = :id
                """)
                .param("id", id)
                .param("status", status.name())
                .param("reviewerId", reviewerId)
                .param("reviewerMessage", reviewerMessage)
                .update();
    }

    private static ArtistReviewSummary map(ResultSet resultSet, int rowNumber)
            throws SQLException {
        Long reviewerId = resultSet.getObject("reviewer_id", Long.class);
        OffsetDateTime reviewedAt = resultSet.getObject("reviewed_at", OffsetDateTime.class);
        return new ArtistReviewSummary(
                Long.toString(resultSet.getLong("id")),
                Long.toString(resultSet.getLong("artist_id")),
                resultSet.getString("name"),
                resultSet.getString("type"),
                resultSet.getString("note"),
                resultSet.getString("artist_status"),
                resultSet.getString("status"),
                Long.toString(resultSet.getLong("submitter_id")),
                resultSet.getString("submitter_name"),
                reviewerId == null ? null : Long.toString(reviewerId),
                resultSet.getString("reviewer_name"),
                resultSet.getString("reviewer_message"),
                resultSet.getObject("created_at", OffsetDateTime.class).toInstant(),
                reviewedAt == null ? null : reviewedAt.toInstant());
    }

    private static String rawContainsPattern(String query) {
        return "%" + query.strip().toLowerCase(Locale.ROOT)
                .replace("\\", "\\\\")
                .replace("%", "\\%")
                .replace("_", "\\_") + "%";
    }
}
