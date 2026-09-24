package org.kirakara.server.tag;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.kirakara.server.common.api.PageResponse;
import org.kirakara.server.common.text.SearchNormalizer;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class TagRepository {

    private static final String VIEW_COLUMNS = """
            t.id, t.name, t.status, t.merged_into_id,
            merged.name AS merged_into_name,
            (SELECT count(*) FROM song_tags st WHERE st.tag_id = t.id) AS usage_count
            """;

    private final JdbcClient jdbcClient;

    public TagRepository(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    public PageResponse<TagView> findPage(
            String query, String status, int page, int pageSize) {
        boolean searching = query != null && !query.isBlank();
        boolean filteringStatus = status != null && !status.isBlank();
        StringBuilder where = new StringBuilder(" WHERE 1 = 1\n");
        if (searching) {
            where.append("""
                     AND (
                         t.normalized_name LIKE :pattern ESCAPE '\\'
                         OR EXISTS (
                             SELECT 1 FROM tag_aliases ta
                             WHERE ta.tag_id = t.id
                               AND ta.normalized_alias LIKE :pattern ESCAPE '\\'
                         )
                     )
                    """);
        }
        if (filteringStatus) {
            where.append(" AND t.status = :status\n");
        }

        JdbcClient.StatementSpec count = jdbcClient.sql("SELECT count(*) FROM tags t" + where);
        JdbcClient.StatementSpec rows = jdbcClient.sql("""
                SELECT
                """ + VIEW_COLUMNS + """
                FROM tags t
                LEFT JOIN tags merged ON merged.id = t.merged_into_id
                """ + where + """
                ORDER BY t.normalized_name, t.id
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

        long total = count.query(Long.class).single();
        List<TagView> items = rows
                .param("limit", pageSize)
                .param("offset", (long) (page - 1) * pageSize)
                .query((resultSet, rowNumber) -> mapView(resultSet))
                .list();
        return new PageResponse<>(items, page, pageSize, total);
    }

    public Optional<TagView> findById(long id) {
        return findViewById(id, false);
    }

    public Optional<TagView> lockById(long id) {
        return findViewById(id, true);
    }

    private Optional<TagView> findViewById(long id, boolean lock) {
        String suffix = lock ? " FOR UPDATE OF t" : "";
        return jdbcClient.sql("""
                SELECT
                """ + VIEW_COLUMNS + """
                FROM tags t
                LEFT JOIN tags merged ON merged.id = t.merged_into_id
                WHERE t.id = :id
                """ + suffix)
                .param("id", id)
                .query((resultSet, rowNumber) -> mapView(resultSet))
                .optional();
    }

    public Optional<TagDetail> findDetailById(long id) {
        Optional<TagView> tag = findById(id);
        if (tag.isEmpty()) {
            return Optional.empty();
        }
        List<TagDetail.Alias> aliases = jdbcClient.sql("""
                SELECT id, alias
                FROM tag_aliases
                WHERE tag_id = :tagId
                ORDER BY id
                """)
                .param("tagId", id)
                .query((resultSet, rowNumber) -> new TagDetail.Alias(
                        Long.toString(resultSet.getLong("id")),
                        resultSet.getString("alias")))
                .list();
        return Optional.of(new TagDetail(tag.get(), aliases));
    }

    public List<TagSuggestion> findSuggestions(String query, int limit) {
        String normalized = SearchNormalizer.normalize(query);
        return jdbcClient.sql("""
                WITH candidates AS (
                    SELECT COALESCE(t.merged_into_id, t.id) AS canonical_id,
                           t.name AS matched_text,
                           CASE
                               WHEN t.normalized_name = :normalized THEN 0
                               WHEN t.normalized_name LIKE :prefix ESCAPE '\\' THEN 2
                               ELSE 4
                           END AS match_rank,
                           CASE
                               WHEN t.normalized_name = :normalized THEN 'NAME_EXACT'
                               WHEN t.normalized_name LIKE :prefix ESCAPE '\\' THEN 'NAME_PREFIX'
                               ELSE 'NAME_CONTAINS'
                           END AS match_type
                    FROM tags t
                    WHERE t.status IN ('ACTIVE', 'PENDING', 'MERGED')
                      AND t.normalized_name LIKE :contains ESCAPE '\\'
                    UNION ALL
                    SELECT COALESCE(t.merged_into_id, t.id) AS canonical_id,
                           ta.alias AS matched_text,
                           CASE
                               WHEN ta.normalized_alias = :normalized THEN 1
                               WHEN ta.normalized_alias LIKE :prefix ESCAPE '\\' THEN 3
                               ELSE 5
                           END AS match_rank,
                           CASE
                               WHEN ta.normalized_alias = :normalized THEN 'ALIAS_EXACT'
                               WHEN ta.normalized_alias LIKE :prefix ESCAPE '\\' THEN 'ALIAS_PREFIX'
                               ELSE 'ALIAS_CONTAINS'
                           END AS match_type
                    FROM tag_aliases ta
                    JOIN tags t ON t.id = ta.tag_id
                    WHERE t.status IN ('ACTIVE', 'PENDING', 'MERGED')
                      AND ta.normalized_alias LIKE :contains ESCAPE '\\'
                ), best AS (
                    SELECT DISTINCT ON (canonical_id)
                           canonical_id, matched_text, match_rank, match_type
                    FROM candidates
                    ORDER BY canonical_id, match_rank, length(matched_text), matched_text
                )
                SELECT t.id, t.name, t.status, best.matched_text, best.match_type
                FROM best
                JOIN tags t ON t.id = best.canonical_id
                WHERE t.status IN ('ACTIVE', 'PENDING')
                ORDER BY best.match_rank, t.normalized_name, t.id
                LIMIT :limit
                """)
                .param("normalized", normalized)
                .param("prefix", SearchNormalizer.prefixPattern(query))
                .param("contains", SearchNormalizer.containsPattern(query))
                .param("limit", limit)
                .query((resultSet, rowNumber) -> new TagSuggestion(
                        Long.toString(resultSet.getLong("id")),
                        resultSet.getString("name"),
                        resultSet.getString("status"),
                        resultSet.getString("match_type"),
                        resultSet.getString("matched_text")))
                .list();
    }

    public List<TagView> findByIds(Set<Long> ids) {
        if (ids.isEmpty()) {
            return List.of();
        }
        return jdbcClient.sql("""
                SELECT
                """ + VIEW_COLUMNS + """
                FROM tags t
                LEFT JOIN tags merged ON merged.id = t.merged_into_id
                WHERE t.id IN (:ids)
                ORDER BY t.id
                """)
                .param("ids", ids)
                .query((resultSet, rowNumber) -> mapView(resultSet))
                .list();
    }

    public long create(
            String name,
            String normalizedName,
            TagStatus status,
            long createdBy) {
        return jdbcClient.sql("""
                INSERT INTO tags (
                    name, normalized_name, status, created_by
                ) VALUES (
                    :name, :normalizedName, :status, :createdBy
                )
                RETURNING id
                """)
                .param("name", name)
                .param("normalizedName", normalizedName)
                .param("status", status.name())
                .param("createdBy", createdBy)
                .query(Long.class)
                .single();
    }

    public void update(long id, String name, String normalizedName, TagStatus status) {
        jdbcClient.sql("""
                UPDATE tags
                SET name = :name,
                    normalized_name = :normalizedName,
                    status = :status,
                    merged_into_id = NULL,
                    updated_at = CURRENT_TIMESTAMP
                WHERE id = :id
                """)
                .param("id", id)
                .param("name", name)
                .param("normalizedName", normalizedName)
                .param("status", status.name())
                .update();
    }

    public void replaceAliases(long tagId, List<TagAliasInput> aliases) {
        jdbcClient.sql("DELETE FROM tag_aliases WHERE tag_id = :tagId")
                .param("tagId", tagId)
                .update();
        for (TagAliasInput alias : aliases) {
            jdbcClient.sql("""
                    INSERT INTO tag_aliases (tag_id, alias, normalized_alias)
                    VALUES (:tagId, :alias, :normalizedAlias)
                    """)
                    .param("tagId", tagId)
                    .param("alias", alias.alias())
                    .param("normalizedAlias", SearchNormalizer.normalize(alias.alias()))
                    .update();
        }
    }

    public void lockNormalizedTerms(List<String> normalizedTerms) {
        for (String term : normalizedTerms) {
            jdbcClient.sql("SELECT pg_advisory_xact_lock(hashtext(:term))")
                    .param("term", term)
                    .query((resultSet, rowNumber) -> 0)
                    .single();
        }
    }

    public boolean hasDuplicateTerm(List<String> normalizedTerms, Long excludedCanonicalId) {
        long excluded = excludedCanonicalId == null ? -1 : excludedCanonicalId;
        return jdbcClient.sql("""
                SELECT EXISTS (
                    SELECT 1
                    FROM tags t
                    WHERE t.normalized_name IN (:terms)
                      AND COALESCE(t.merged_into_id, t.id) <> :excluded
                    UNION ALL
                    SELECT 1
                    FROM tag_aliases ta
                    JOIN tags t ON t.id = ta.tag_id
                    WHERE ta.normalized_alias IN (:terms)
                      AND COALESCE(t.merged_into_id, t.id) <> :excluded
                )
                """)
                .param("terms", normalizedTerms)
                .param("excluded", excluded)
                .query(Boolean.class)
                .single();
    }

    public void lockIds(Set<Long> ids) {
        jdbcClient.sql("""
                SELECT id
                FROM tags
                WHERE id IN (:ids)
                ORDER BY id
                FOR UPDATE
                """)
                .param("ids", ids)
                .query(Long.class)
                .list();
    }

    public TagMergePreview mergePreview(long sourceId, long targetId) {
        Optional<TagView> source = findById(sourceId);
        Optional<TagView> target = findById(targetId);
        if (source.isEmpty() || target.isEmpty()) {
            return null;
        }
        long sourceSongs = usageCount(sourceId);
        long targetSongs = usageCount(targetId);
        long overlap = jdbcClient.sql("""
                SELECT count(*)
                FROM song_tags source
                JOIN song_tags target ON target.song_id = source.song_id
                WHERE source.tag_id = :sourceId
                  AND target.tag_id = :targetId
                """)
                .param("sourceId", sourceId)
                .param("targetId", targetId)
                .query(Long.class)
                .single();
        return new TagMergePreview(
                source.get(),
                target.get(),
                sourceSongs,
                targetSongs,
                overlap,
                sourceSongs - overlap);
    }

    public TagDeletePreview deletePreview(long tagId) {
        Optional<TagView> tag = findById(tagId);
        if (tag.isEmpty()) {
            return null;
        }
        long submissionCount = jdbcClient.sql(
                        "SELECT count(*) FROM submission_tags WHERE tag_id = :tagId")
                .param("tagId", tagId)
                .query(Long.class)
                .single();
        long mergedSourceCount = jdbcClient.sql(
                        "SELECT count(*) FROM tags WHERE merged_into_id = :tagId")
                .param("tagId", tagId)
                .query(Long.class)
                .single();
        return new TagDeletePreview(
                tag.get(), usageCount(tagId), submissionCount, mergedSourceCount);
    }

    public void mergeSongLinks(long sourceId, long targetId) {
        jdbcClient.sql("""
                DELETE FROM song_tags source
                USING song_tags target
                WHERE source.tag_id = :sourceId
                  AND target.tag_id = :targetId
                  AND target.song_id = source.song_id
                """)
                .param("sourceId", sourceId)
                .param("targetId", targetId)
                .update();
        jdbcClient.sql("""
                UPDATE song_tags
                SET tag_id = :targetId
                WHERE tag_id = :sourceId
                """)
                .param("sourceId", sourceId)
                .param("targetId", targetId)
                .update();
    }

    public void markMerged(long sourceId, long targetId) {
        jdbcClient.sql("""
                UPDATE tags
                SET status = 'MERGED',
                    merged_into_id = :targetId,
                    updated_at = CURRENT_TIMESTAMP
                WHERE id = :sourceId
                """)
                .param("sourceId", sourceId)
                .param("targetId", targetId)
                .update();
    }

    public void deleteLinksAndTag(long tagId) {
        jdbcClient.sql("DELETE FROM song_tags WHERE tag_id = :tagId")
                .param("tagId", tagId)
                .update();
        jdbcClient.sql("DELETE FROM submission_tags WHERE tag_id = :tagId")
                .param("tagId", tagId)
                .update();
        jdbcClient.sql("DELETE FROM tags WHERE id = :tagId")
                .param("tagId", tagId)
                .update();
    }

    private long usageCount(long tagId) {
        return jdbcClient.sql("SELECT count(*) FROM song_tags WHERE tag_id = :tagId")
                .param("tagId", tagId)
                .query(Long.class)
                .single();
    }

    private static TagView mapView(java.sql.ResultSet resultSet) throws java.sql.SQLException {
        Long mergedIntoId = resultSet.getObject("merged_into_id", Long.class);
        return new TagView(
                Long.toString(resultSet.getLong("id")),
                resultSet.getString("name"),
                resultSet.getString("status"),
                mergedIntoId == null ? null : mergedIntoId.toString(),
                resultSet.getString("merged_into_name"),
                resultSet.getLong("usage_count"));
    }
}
