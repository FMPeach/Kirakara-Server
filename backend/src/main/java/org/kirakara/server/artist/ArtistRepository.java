package org.kirakara.server.artist;

import static org.kirakara.server.common.jdbc.JdbcArrays.idStrings;

import java.util.List;
import java.util.Optional;
import org.kirakara.server.common.api.PageResponse;
import org.kirakara.server.common.text.SearchNormalizer;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class ArtistRepository {

    private static final String CATEGORY_IDS = """
            ARRAY(
                SELECT ac.category_id
                FROM artist_categories ac
                JOIN categories c ON c.id = ac.category_id
                WHERE ac.artist_id = a.id
                ORDER BY c.sort_order, c.id
            ) AS category_ids
            """;

    private final JdbcClient jdbcClient;

    public ArtistRepository(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    public PageResponse<ArtistSummary> findPage(String query, int page, int pageSize) {
        boolean searching = query != null && !query.isBlank();
        String where = searching
                ? """
                  WHERE a.normalized_name LIKE :pattern ESCAPE '\\'
                     OR EXISTS (
                         SELECT 1 FROM artist_aliases aa
                         WHERE aa.artist_id = a.id
                           AND aa.normalized_alias LIKE :pattern ESCAPE '\\'
                     )
                  """
                : "";

        JdbcClient.StatementSpec count = jdbcClient.sql("SELECT count(*) FROM artists a " + where);
        JdbcClient.StatementSpec rows = jdbcClient.sql("""
                SELECT a.id, a.name, a.type, a.note, a.avatar_uri, a.status,
                """ + CATEGORY_IDS + " FROM artists a " + where + """
                ORDER BY a.id
                LIMIT :limit OFFSET :offset
                """);
        if (searching) {
            String pattern = SearchNormalizer.containsPattern(query);
            count = count.param("pattern", pattern);
            rows = rows.param("pattern", pattern);
        }

        long total = count.query(Long.class).single();
        List<ArtistSummary> items = rows
                .param("limit", pageSize)
                .param("offset", (long) (page - 1) * pageSize)
                .query((resultSet, rowNumber) -> new ArtistSummary(
                        Long.toString(resultSet.getLong("id")),
                        resultSet.getString("name"),
                        resultSet.getString("type"),
                        resultSet.getString("note"),
                        resultSet.getString("avatar_uri"),
                        resultSet.getString("status"),
                        idStrings(resultSet, "category_ids")))
                .list();
        return new PageResponse<>(items, page, pageSize, total);
    }

    public Optional<ArtistDetail> findById(long id) {
        Optional<ArtistSummary> artist = jdbcClient.sql("""
                SELECT a.id, a.name, a.type, a.note, a.avatar_uri, a.status,
                """ + CATEGORY_IDS + """
                FROM artists a
                WHERE a.id = :id
                """)
                .param("id", id)
                .query((resultSet, rowNumber) -> new ArtistSummary(
                        Long.toString(resultSet.getLong("id")),
                        resultSet.getString("name"),
                        resultSet.getString("type"),
                        resultSet.getString("note"),
                        resultSet.getString("avatar_uri"),
                        resultSet.getString("status"),
                        idStrings(resultSet, "category_ids")))
                .optional();
        if (artist.isEmpty()) {
            return Optional.empty();
        }

        List<ArtistDetail.Alias> aliases = jdbcClient.sql("""
                SELECT id, alias, language
                FROM artist_aliases
                WHERE artist_id = :artistId
                ORDER BY id
                """)
                .param("artistId", id)
                .query((resultSet, rowNumber) -> new ArtistDetail.Alias(
                        Long.toString(resultSet.getLong("id")),
                        resultSet.getString("alias"),
                        resultSet.getString("language")))
                .list();
        return Optional.of(new ArtistDetail(artist.get(), aliases));
    }
}
