package org.kirakara.server.artist;

import static org.kirakara.server.common.jdbc.JdbcArrays.idStrings;

import java.util.List;
import java.util.Optional;
import java.util.Set;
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
        return findPage(query, null, page, pageSize);
    }

    public PageResponse<ArtistSummary> findPage(
            String query, ArtistStatus status, int page, int pageSize) {
        boolean searching = query != null && !query.isBlank();
        StringBuilder where = new StringBuilder(" WHERE 1 = 1\n");
        if (searching) {
            where.append("""
                   AND (
                       a.normalized_name LIKE :pattern ESCAPE '\\'
                       OR EXISTS (
                         SELECT 1 FROM artist_aliases aa
                         WHERE aa.artist_id = a.id
                           AND aa.normalized_alias LIKE :pattern ESCAPE '\\'
                       )
                   )
                  """);
        }
        if (status != null) {
            where.append(" AND a.status = :status\n");
        }

        JdbcClient.StatementSpec count = jdbcClient.sql("SELECT count(*) FROM artists a " + where);
        JdbcClient.StatementSpec rows = jdbcClient.sql("""
                SELECT a.id, a.name, a.type, a.note, a.avatar_uri, a.status,
                """ + CATEGORY_IDS + " FROM artists a " + where + """
                ORDER BY a.id DESC
                LIMIT :limit OFFSET :offset
                """);
        if (searching) {
            String pattern = SearchNormalizer.containsPattern(query);
            count = count.param("pattern", pattern);
            rows = rows.param("pattern", pattern);
        }
        if (status != null) {
            count = count.param("status", status.name());
            rows = rows.param("status", status.name());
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

    public Optional<ArtistSummary> findByNormalizedName(String normalizedName) {
        return jdbcClient.sql("""
                SELECT a.id, a.name, a.type, a.note, a.avatar_uri, a.status,
                """ + CATEGORY_IDS + """
                FROM artists a
                WHERE a.normalized_name = :normalizedName
                ORDER BY CASE a.status
                    WHEN 'ACTIVE' THEN 0
                    WHEN 'PENDING' THEN 1
                    ELSE 2
                END, a.id
                LIMIT 1
                """)
                .param("normalizedName", normalizedName)
                .query((resultSet, rowNumber) -> new ArtistSummary(
                        Long.toString(resultSet.getLong("id")),
                        resultSet.getString("name"),
                        resultSet.getString("type"),
                        resultSet.getString("note"),
                        resultSet.getString("avatar_uri"),
                        resultSet.getString("status"),
                        idStrings(resultSet, "category_ids")))
                .optional();
    }

    public void lockNormalizedName(String normalizedName) {
        jdbcClient.sql("SELECT pg_advisory_xact_lock(hashtext(:normalizedName))")
                .param("normalizedName", normalizedName)
                .query((resultSet, rowNumber) -> 1)
                .single();
    }

    public boolean hasActiveNormalizedNameExcept(String normalizedName, long excludedId) {
        return jdbcClient.sql("""
                SELECT EXISTS (
                    SELECT 1
                    FROM artists
                    WHERE normalized_name = :normalizedName
                      AND status = 'ACTIVE'
                      AND id <> :excludedId
                )
                """)
                .param("normalizedName", normalizedName)
                .param("excludedId", excludedId)
                .query(Boolean.class)
                .single();
    }

    public Optional<ArtistSummary> lockSummary(long id) {
        return jdbcClient.sql("""
                SELECT a.id, a.name, a.type, a.note, a.avatar_uri, a.status,
                """ + CATEGORY_IDS + """
                FROM artists a
                WHERE a.id = :id
                FOR UPDATE OF a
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
    }

    public List<ArtistSuggestion> findSuggestions(String query, int limit) {
        String normalized = SearchNormalizer.normalize(query);
        return jdbcClient.sql("""
                WITH candidates AS (
                    SELECT a.id, a.name, a.type, a.status, a.name AS matched_text,
                           CASE
                               WHEN a.normalized_name = :normalized THEN 0
                               WHEN a.normalized_name LIKE :prefix ESCAPE '\\' THEN 2
                               ELSE 4
                           END AS match_rank,
                           CASE
                               WHEN a.normalized_name = :normalized THEN 'NAME_EXACT'
                               WHEN a.normalized_name LIKE :prefix ESCAPE '\\' THEN 'NAME_PREFIX'
                               ELSE 'NAME_CONTAINS'
                           END AS match_type
                    FROM artists a
                    WHERE a.status = 'ACTIVE'
                      AND a.normalized_name LIKE :contains ESCAPE '\\'
                    UNION ALL
                    SELECT a.id, a.name, a.type, a.status, aa.alias AS matched_text,
                           CASE
                               WHEN aa.normalized_alias = :normalized THEN 1
                               WHEN aa.normalized_alias LIKE :prefix ESCAPE '\\' THEN 3
                               ELSE 5
                           END AS match_rank,
                           CASE
                               WHEN aa.normalized_alias = :normalized THEN 'ALIAS_EXACT'
                               WHEN aa.normalized_alias LIKE :prefix ESCAPE '\\' THEN 'ALIAS_PREFIX'
                               ELSE 'ALIAS_CONTAINS'
                           END AS match_type
                    FROM artist_aliases aa
                    JOIN artists a ON a.id = aa.artist_id
                    WHERE a.status = 'ACTIVE'
                      AND aa.normalized_alias LIKE :contains ESCAPE '\\'
                ), best AS (
                    SELECT DISTINCT ON (id)
                           id, name, type, status, matched_text, match_rank, match_type
                    FROM candidates
                    ORDER BY id, match_rank, length(matched_text), matched_text
                )
                SELECT id, name, type, status, matched_text, match_type
                FROM best
                ORDER BY match_rank, lower(name), id
                LIMIT :limit
                """)
                .param("normalized", normalized)
                .param("prefix", SearchNormalizer.prefixPattern(query))
                .param("contains", SearchNormalizer.containsPattern(query))
                .param("limit", limit)
                .query((resultSet, rowNumber) -> new ArtistSuggestion(
                        Long.toString(resultSet.getLong("id")),
                        resultSet.getString("name"),
                        resultSet.getString("type"),
                        resultSet.getString("status"),
                        resultSet.getString("match_type"),
                        resultSet.getString("matched_text")))
                .list();
    }

    public long countActiveByIds(Set<Long> ids) {
        if (ids.isEmpty()) {
            return 0;
        }
        return jdbcClient.sql("""
                SELECT count(*)
                FROM artists
                WHERE id IN (:ids)
                  AND status = 'ACTIVE'
                """)
                .param("ids", ids)
                .query(Long.class)
                .single();
    }

    public long countAvailableForSubmissionByIds(Set<Long> ids) {
        if (ids.isEmpty()) {
            return 0;
        }
        return jdbcClient.sql("""
                SELECT count(*)
                FROM artists
                WHERE id IN (:ids)
                  AND status IN ('ACTIVE', 'PENDING')
                """)
                .param("ids", ids)
                .query(Long.class)
                .single();
    }

    public long create(
            String name,
            String normalizedName,
            String type,
            String note,
            String avatarUri,
            ArtistStatus status) {
        return jdbcClient.sql("""
                INSERT INTO artists (
                    name, normalized_name, type, note, avatar_uri, status
                ) VALUES (
                    :name, :normalizedName, :type, :note, :avatarUri, :status
                )
                RETURNING id
                """)
                .param("name", name)
                .param("normalizedName", normalizedName)
                .param("type", type)
                .param("note", note)
                .param("avatarUri", avatarUri)
                .param("status", status.name())
                .query(Long.class)
                .single();
    }

    public void update(
            long id,
            String name,
            String normalizedName,
            String type,
            String note,
            String avatarUri,
            ArtistStatus status) {
        jdbcClient.sql("""
                UPDATE artists
                SET name = :name,
                    normalized_name = :normalizedName,
                    type = :type,
                    note = :note,
                    avatar_uri = :avatarUri,
                    status = :status,
                    updated_at = CURRENT_TIMESTAMP
                WHERE id = :id
                """)
                .param("id", id)
                .param("name", name)
                .param("normalizedName", normalizedName)
                .param("type", type)
                .param("note", note)
                .param("avatarUri", avatarUri)
                .param("status", status.name())
                .update();
    }

    public void replaceAliases(long artistId, List<ArtistAliasInput> aliases) {
        jdbcClient.sql("DELETE FROM artist_aliases WHERE artist_id = :artistId")
                .param("artistId", artistId)
                .update();
        for (ArtistAliasInput alias : aliases) {
            jdbcClient.sql("""
                    INSERT INTO artist_aliases (
                        artist_id, alias, normalized_alias, language
                    ) VALUES (
                        :artistId, :alias, :normalizedAlias, :language
                    )
                    """)
                    .param("artistId", artistId)
                    .param("alias", alias.alias())
                    .param("normalizedAlias", SearchNormalizer.normalize(alias.alias()))
                    .param("language", alias.language())
                    .update();
        }
    }

    public void replaceCategories(long artistId, List<Long> categoryIds) {
        jdbcClient.sql("DELETE FROM artist_categories WHERE artist_id = :artistId")
                .param("artistId", artistId)
                .update();
        for (long categoryId : categoryIds) {
            jdbcClient.sql("""
                    INSERT INTO artist_categories (artist_id, category_id)
                    VALUES (:artistId, :categoryId)
                    """)
                    .param("artistId", artistId)
                    .param("categoryId", categoryId)
                    .update();
        }
    }

    public long countSongReferences(long artistId) {
        return jdbcClient.sql("""
                SELECT count(*)
                FROM songs song
                LEFT JOIN song_deletion_requests deletion
                  ON deletion.song_id = song.id
                WHERE (
                    song.status <> 'DELETED'
                    OR COALESCE(deletion.state, 'PURGED') <> 'PURGED'
                )
                  AND (
                      song.primary_artist_id = :artistId
                      OR EXISTS (
                          SELECT 1 FROM song_artists relation
                          WHERE relation.song_id = song.id
                            AND relation.artist_id = :artistId
                      )
                      OR EXISTS (
                          SELECT 1 FROM song_credits credit
                          WHERE credit.song_id = song.id
                            AND credit.entity_id = :artistId
                      )
                  )
                """)
                .param("artistId", artistId)
                .query(Long.class)
                .single();
    }

    public PageResponse<ArtistSongReference> findSongReferences(
            long artistId, int page, int pageSize) {
        String where = """
                FROM songs song
                LEFT JOIN song_deletion_requests deletion
                  ON deletion.song_id = song.id
                WHERE (
                    song.status <> 'DELETED'
                    OR COALESCE(deletion.state, 'PURGED') <> 'PURGED'
                )
                  AND (
                      song.primary_artist_id = :artistId
                      OR EXISTS (
                          SELECT 1 FROM song_artists relation
                          WHERE relation.song_id = song.id
                            AND relation.artist_id = :artistId
                      )
                      OR EXISTS (
                          SELECT 1 FROM song_credits credit
                          WHERE credit.song_id = song.id
                            AND credit.entity_id = :artistId
                      )
                  )
                """;
        long total = jdbcClient.sql("SELECT count(*) " + where)
                .param("artistId", artistId)
                .query(Long.class)
                .single();
        List<ArtistSongReference> items = jdbcClient.sql("""
                SELECT song.id, song.title, song.artist_line, song.status,
                       song.primary_artist_id = :artistId AS primary_artist,
                       EXISTS (
                           SELECT 1 FROM song_artists relation
                           WHERE relation.song_id = song.id
                             AND relation.artist_id = :artistId
                       ) AS related_artist,
                       EXISTS (
                           SELECT 1 FROM song_credits credit
                           WHERE credit.song_id = song.id
                             AND credit.entity_id = :artistId
                       ) AS credited
                """ + where + """
                ORDER BY song.id
                LIMIT :limit OFFSET :offset
                """)
                .param("artistId", artistId)
                .param("limit", pageSize)
                .param("offset", (long) (page - 1) * pageSize)
                .query((resultSet, rowNumber) -> new ArtistSongReference(
                        Long.toString(resultSet.getLong("id")),
                        resultSet.getString("title"),
                        resultSet.getString("artist_line"),
                        resultSet.getString("status"),
                        resultSet.getBoolean("primary_artist"),
                        resultSet.getBoolean("related_artist"),
                        resultSet.getBoolean("credited")))
                .list();
        return new PageResponse<>(items, page, pageSize, total);
    }

    public void deleteAndDetachHistory(long artistId) {
        jdbcClient.sql("""
                UPDATE songs
                SET primary_artist_id = NULL, updated_at = CURRENT_TIMESTAMP
                WHERE primary_artist_id = :artistId
                """)
                .param("artistId", artistId)
                .update();
        jdbcClient.sql("DELETE FROM song_artists WHERE artist_id = :artistId")
                .param("artistId", artistId)
                .update();
        jdbcClient.sql("UPDATE song_credits SET entity_id = NULL WHERE entity_id = :artistId")
                .param("artistId", artistId)
                .update();
        jdbcClient.sql("""
                UPDATE submissions
                SET primary_artist_id = NULL, updated_at = CURRENT_TIMESTAMP
                WHERE primary_artist_id = :artistId
                """)
                .param("artistId", artistId)
                .update();
        jdbcClient.sql("DELETE FROM submission_artists WHERE artist_id = :artistId")
                .param("artistId", artistId)
                .update();
        jdbcClient.sql("DELETE FROM artist_review_requests WHERE artist_id = :artistId")
                .param("artistId", artistId)
                .update();
        jdbcClient.sql("DELETE FROM artists WHERE id = :artistId")
                .param("artistId", artistId)
                .update();
    }
}
