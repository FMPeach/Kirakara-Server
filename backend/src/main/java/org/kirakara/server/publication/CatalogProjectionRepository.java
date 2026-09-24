package org.kirakara.server.publication;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class CatalogProjectionRepository {

    static final String DEFAULT_COVER_COLOR = "7c6cf2";

    private static final Pattern COVER_COLOR = Pattern.compile("^[0-9a-fA-F]{6}$");

    private final JdbcClient jdbcClient;

    CatalogProjectionRepository(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    List<PublicArtist> findArtists() {
        Map<Long, List<String>> categories = groupedStrings("""
                SELECT ac.artist_id AS owner_id, ac.category_id::text AS value
                FROM artist_categories ac
                JOIN artists a ON a.id = ac.artist_id
                WHERE a.status = 'ACTIVE'
                ORDER BY ac.artist_id, ac.category_id
                """);
        return jdbcClient.sql("""
                SELECT id, name, type, note, avatar_uri
                FROM artists
                WHERE status = 'ACTIVE'
                ORDER BY id
                """)
                .query((resultSet, rowNumber) -> new PublicArtist(
                        id(resultSet, "id"),
                        resultSet.getString("name"),
                        resultSet.getString("type"),
                        copy(categories.get(resultSet.getLong("id"))),
                        resultSet.getString("note"),
                        resultSet.getString("avatar_uri")))
                .list();
    }

    List<PublicCategory> findCategories() {
        return jdbcClient.sql("""
                SELECT id, type, name, note, sort_order
                FROM categories
                WHERE status = 'ACTIVE'
                ORDER BY type, sort_order, id
                """)
                .query((resultSet, rowNumber) -> new PublicCategory(
                        id(resultSet, "id"),
                        resultSet.getString("type"),
                        resultSet.getString("name"),
                        resultSet.getString("note"),
                        resultSet.getInt("sort_order")))
                .list();
    }

    List<PublicSong> findSongs() {
        Map<Long, List<PublicArtistRef>> artistRefs = grouped(
                """
                SELECT sa.song_id AS owner_id, sa.artist_id, sa.role, sa.display
                FROM song_artists sa
                JOIN songs s ON s.id = sa.song_id
                WHERE s.status = 'PUBLISHED'
                ORDER BY sa.song_id, sa.sort_order
                """,
                resultSet -> new PublicArtistRef(
                        id(resultSet, "artist_id"),
                        resultSet.getString("role"),
                        resultSet.getBoolean("display")));
        Map<Long, List<PublicCredit>> credits = grouped(
                """
                SELECT sc.song_id AS owner_id, sc.name, sc.role, sc.entity_id, sc.display
                FROM song_credits sc
                JOIN songs s ON s.id = sc.song_id
                WHERE s.status = 'PUBLISHED'
                ORDER BY sc.song_id, sc.sort_order
                """,
                resultSet -> {
                    Long entityId = resultSet.getObject("entity_id", Long.class);
                    return new PublicCredit(
                            resultSet.getString("name"),
                            resultSet.getString("role"),
                            entityId == null ? null : entityId.toString(),
                            resultSet.getBoolean("display"));
                });
        Map<Long, List<String>> categories = groupedStrings("""
                SELECT sc.song_id AS owner_id, sc.category_id::text AS value
                FROM song_categories sc
                JOIN songs s ON s.id = sc.song_id
                WHERE s.status = 'PUBLISHED'
                ORDER BY sc.song_id, sc.category_id
                """);
        Map<Long, List<String>> workIds = groupedStrings("""
                SELECT swi.song_id AS owner_id, swi.value
                FROM song_work_ids swi
                JOIN songs s ON s.id = swi.song_id
                WHERE s.status = 'PUBLISHED'
                ORDER BY swi.song_id, swi.sort_order
                """);
        Map<Long, List<String>> tags = groupedStrings("""
                SELECT st.song_id AS owner_id, t.name AS value
                FROM song_tags st
                JOIN songs s ON s.id = st.song_id
                JOIN tags t ON t.id = st.tag_id
                WHERE s.status = 'PUBLISHED' AND t.status = 'ACTIVE'
                ORDER BY st.song_id, st.sort_order
                """);
        Map<Long, List<String>> searchHints = groupedStrings("""
                SELECT ssh.song_id AS owner_id, ssh.value
                FROM song_search_hints ssh
                JOIN songs s ON s.id = ssh.song_id
                WHERE s.status = 'PUBLISHED'
                ORDER BY ssh.song_id, ssh.sort_order
                """);
        Map<Long, List<PublicAsset>> assets = grouped(
                """
                SELECT s.id AS owner_id, a.type, preferred.uri, a.version,
                       a.sha256, a.size, a.state
                FROM songs s
                JOIN assets a ON a.song_revision_id = s.current_revision_id
                LEFT JOIN LATERAL (
                    SELECT al.uri
                    FROM asset_locations al
                    WHERE al.asset_id = a.id AND al.enabled
                    ORDER BY al.priority, al.id
                    LIMIT 1
                ) preferred ON TRUE
                WHERE s.status = 'PUBLISHED'
                  AND a.state = 'READY'
                  AND preferred.uri IS NOT NULL
                ORDER BY s.id, CASE a.type
                    WHEN 'video' THEN 1
                    WHEN 'vocal' THEN 2
                    WHEN 'inst' THEN 3
                    WHEN 'cover' THEN 4
                    WHEN 'krl' THEN 5
                    ELSE 99
                END
                """,
                resultSet -> {
                    String hash = resultSet.getString("sha256");
                    return new PublicAsset(
                            resultSet.getString("type"),
                            resultSet.getString("uri"),
                            resultSet.getInt("version"),
                            hash == null ? null : "sha256:" + hash,
                            resultSet.getLong("size"));
                });

        return jdbcClient.sql("""
                SELECT s.id, s.title, s.artist_line, s.primary_artist_id,
                       s.cover_color, COALESCE(ss.play_count, 0) AS play_count
                FROM songs s
                LEFT JOIN song_stats ss ON ss.song_id = s.id
                WHERE s.status = 'PUBLISHED'
                ORDER BY s.id
                """)
                .query((resultSet, rowNumber) -> {
                    long songId = resultSet.getLong("id");
                    Long primaryArtistId = resultSet.getObject("primary_artist_id", Long.class);
                    return new PublicSong(
                            Long.toString(songId),
                            resultSet.getString("title"),
                            resultSet.getString("artist_line"),
                            primaryArtistId == null ? null : primaryArtistId.toString(),
                            copy(artistRefs.get(songId)),
                            copy(credits.get(songId)),
                            copy(categories.get(songId)),
                            copy(workIds.get(songId)),
                            copy(tags.get(songId)),
                            copy(searchHints.get(songId)),
                            coverColor(resultSet.getString("cover_color")),
                            copy(assets.get(songId)),
                            resultSet.getLong("play_count"));
                })
                .list();
    }

    private Map<Long, List<String>> groupedStrings(String sql) {
        return grouped(sql, resultSet -> resultSet.getString("value"));
    }

    private <T> Map<Long, List<T>> grouped(String sql, RowMapper<T> mapper) {
        Map<Long, List<T>> grouped = new LinkedHashMap<>();
        jdbcClient.sql(sql)
                .query((resultSet, rowNumber) -> {
                    grouped.computeIfAbsent(
                                    resultSet.getLong("owner_id"),
                                    ignored -> new ArrayList<>())
                            .add(mapper.map(resultSet));
                    return 0;
                })
                .list();
        return grouped;
    }

    private static String id(ResultSet resultSet, String column) throws SQLException {
        return Long.toString(resultSet.getLong(column));
    }

    private static String coverColor(String value) {
        if (value == null || !COVER_COLOR.matcher(value).matches()) {
            return DEFAULT_COVER_COLOR;
        }
        return value.toLowerCase(Locale.ROOT);
    }

    private static <T> List<T> copy(List<T> values) {
        return values == null ? List.of() : List.copyOf(values);
    }

    @FunctionalInterface
    private interface RowMapper<T> {
        T map(ResultSet resultSet) throws SQLException;
    }
}
