package org.kirakara.server.category;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.kirakara.server.common.api.PageResponse;
import org.kirakara.server.common.text.SearchNormalizer;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class CategoryRepository {

    private static final String USAGE_COUNT = """
            CASE c.type
                WHEN 'artist' THEN (
                    SELECT count(*) FROM artist_categories ac WHERE ac.category_id = c.id
                )
                ELSE (
                    SELECT count(*) FROM song_categories sc WHERE sc.category_id = c.id
                )
            END AS usage_count
            """;

    private final JdbcClient jdbcClient;

    public CategoryRepository(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    public PageResponse<CategoryView> findPage(
            String query, String type, int page, int pageSize) {
        boolean searching = query != null && !query.isBlank();
        boolean filteringType = type != null && !type.isBlank();
        StringBuilder where = new StringBuilder(" WHERE 1 = 1\n");
        if (searching) {
            where.append(" AND lower(c.name) LIKE :pattern ESCAPE '\\'\n");
        }
        if (filteringType) {
            where.append(" AND c.type = :type\n");
        }

        JdbcClient.StatementSpec count = jdbcClient.sql(
                "SELECT count(*) FROM categories c" + where);
        JdbcClient.StatementSpec rows = jdbcClient.sql("""
                SELECT c.id, c.type, c.name, c.note, c.sort_order, c.status,
                """ + USAGE_COUNT + """
                FROM categories c
                """ + where + """
                ORDER BY c.type, c.sort_order, c.id
                LIMIT :limit OFFSET :offset
                """);
        if (searching) {
            String pattern = SearchNormalizer.containsPattern(query);
            count = count.param("pattern", pattern);
            rows = rows.param("pattern", pattern);
        }
        if (filteringType) {
            count = count.param("type", type);
            rows = rows.param("type", type);
        }

        long total = count.query(Long.class).single();
        List<CategoryView> items = rows
                .param("limit", pageSize)
                .param("offset", (long) (page - 1) * pageSize)
                .query((resultSet, rowNumber) -> new CategoryView(
                        Long.toString(resultSet.getLong("id")),
                        resultSet.getString("type"),
                        resultSet.getString("name"),
                        resultSet.getString("note"),
                        resultSet.getInt("sort_order"),
                        resultSet.getString("status"),
                        resultSet.getLong("usage_count")))
                .list();
        return new PageResponse<>(items, page, pageSize, total);
    }

    public Optional<CategoryView> findById(long id) {
        return findById(id, false);
    }

    public Optional<CategoryView> lockById(long id) {
        return findById(id, true);
    }

    private Optional<CategoryView> findById(long id, boolean lock) {
        String suffix = lock ? " FOR UPDATE OF c" : "";
        return jdbcClient.sql("""
                SELECT c.id, c.type, c.name, c.note, c.sort_order, c.status,
                """ + USAGE_COUNT + """
                FROM categories c
                WHERE c.id = :id
                """ + suffix)
                .param("id", id)
                .query((resultSet, rowNumber) -> new CategoryView(
                        Long.toString(resultSet.getLong("id")),
                        resultSet.getString("type"),
                        resultSet.getString("name"),
                        resultSet.getString("note"),
                        resultSet.getInt("sort_order"),
                        resultSet.getString("status"),
                        resultSet.getLong("usage_count")))
                .optional();
    }

    public long countActiveByIdsAndType(Set<Long> ids, String type) {
        if (ids.isEmpty()) {
            return 0;
        }
        return jdbcClient.sql("""
                SELECT count(*)
                FROM categories
                WHERE id IN (:ids)
                  AND type = :type
                  AND status = 'ACTIVE'
                """)
                .param("ids", ids)
                .param("type", type)
                .query(Long.class)
                .single();
    }

    public long create(
            String type,
            String name,
            String note,
            int order,
            CategoryStatus status) {
        return jdbcClient.sql("""
                INSERT INTO categories (type, name, note, sort_order, status)
                VALUES (:type, :name, :note, :sortOrder, :status)
                RETURNING id
                """)
                .param("type", type)
                .param("name", name)
                .param("note", note)
                .param("sortOrder", order)
                .param("status", status.name())
                .query(Long.class)
                .single();
    }

    public void update(
            long id,
            String type,
            String name,
            String note,
            int order,
            CategoryStatus status) {
        jdbcClient.sql("""
                UPDATE categories
                SET type = :type,
                    name = :name,
                    note = :note,
                    sort_order = :sortOrder,
                    status = :status
                WHERE id = :id
                """)
                .param("id", id)
                .param("type", type)
                .param("name", name)
                .param("note", note)
                .param("sortOrder", order)
                .param("status", status.name())
                .update();
    }

    public void lockIds(Set<Long> ids) {
        jdbcClient.sql("""
                SELECT id
                FROM categories
                WHERE id IN (:ids)
                ORDER BY id
                FOR UPDATE
                """)
                .param("ids", ids)
                .query(Long.class)
                .list();
    }

    public CategoryMergePreview mergePreview(long sourceId, long targetId) {
        Optional<CategoryView> source = findById(sourceId);
        Optional<CategoryView> target = findById(targetId);
        if (source.isEmpty() || target.isEmpty()) {
            return null;
        }
        CategoryView sourceCategory = source.get();
        CategoryView targetCategory = target.get();
        long overlappingUsage = sourceCategory.type().equals(targetCategory.type())
                ? overlappingCatalogUsage(sourceCategory.type(), sourceId, targetId)
                : 0;
        long sourceSubmissions = submissionUsageCount(sourceId);
        long targetSubmissions = submissionUsageCount(targetId);
        long overlappingSubmissions = overlappingSubmissionUsage(sourceId, targetId);
        return new CategoryMergePreview(
                sourceCategory,
                targetCategory,
                sourceCategory.usageCount(),
                targetCategory.usageCount(),
                overlappingUsage,
                sourceCategory.usageCount() - overlappingUsage,
                sourceSubmissions,
                targetSubmissions,
                overlappingSubmissions,
                sourceSubmissions - overlappingSubmissions);
    }

    public CategoryDeletePreview deletePreview(long id) {
        Optional<CategoryView> category = findById(id);
        if (category.isEmpty()) {
            return null;
        }
        CategoryView value = category.get();
        return new CategoryDeletePreview(
                value,
                value.usageCount(),
                submissionUsageCount(id));
    }

    public void mergeCatalogLinks(String type, long sourceId, long targetId) {
        CategoryLink link = categoryLink(type);
        jdbcClient.sql("""
                DELETE FROM %s source
                USING %s target
                WHERE source.category_id = :sourceId
                  AND target.category_id = :targetId
                  AND target.%s = source.%s
                """.formatted(
                        link.table(), link.table(), link.ownerColumn(), link.ownerColumn()))
                .param("sourceId", sourceId)
                .param("targetId", targetId)
                .update();
        jdbcClient.sql("""
                UPDATE %s
                SET category_id = :targetId
                WHERE category_id = :sourceId
                """.formatted(link.table()))
                .param("sourceId", sourceId)
                .param("targetId", targetId)
                .update();
    }

    public void mergeSubmissionLinks(long sourceId, long targetId) {
        jdbcClient.sql("""
                DELETE FROM submission_categories source
                USING submission_categories target
                WHERE source.category_id = :sourceId
                  AND target.category_id = :targetId
                  AND target.submission_id = source.submission_id
                """)
                .param("sourceId", sourceId)
                .param("targetId", targetId)
                .update();
        jdbcClient.sql("""
                UPDATE submission_categories
                SET category_id = :targetId
                WHERE category_id = :sourceId
                """)
                .param("sourceId", sourceId)
                .param("targetId", targetId)
                .update();
    }

    public void deleteCategory(long id) {
        jdbcClient.sql("DELETE FROM categories WHERE id = :id")
                .param("id", id)
                .update();
    }

    public void deleteLinks(String type, long id) {
        CategoryLink link = categoryLink(type);
        jdbcClient.sql("DELETE FROM %s WHERE category_id = :id".formatted(link.table()))
                .param("id", id)
                .update();
        jdbcClient.sql("DELETE FROM submission_categories WHERE category_id = :id")
                .param("id", id)
                .update();
    }

    private long overlappingCatalogUsage(String type, long sourceId, long targetId) {
        CategoryLink link = categoryLink(type);
        return jdbcClient.sql("""
                SELECT count(*)
                FROM %s source
                JOIN %s target ON target.%s = source.%s
                WHERE source.category_id = :sourceId
                  AND target.category_id = :targetId
                """.formatted(
                        link.table(), link.table(), link.ownerColumn(), link.ownerColumn()))
                .param("sourceId", sourceId)
                .param("targetId", targetId)
                .query(Long.class)
                .single();
    }

    private long submissionUsageCount(long categoryId) {
        return jdbcClient.sql("""
                SELECT count(*)
                FROM submission_categories
                WHERE category_id = :categoryId
                """)
                .param("categoryId", categoryId)
                .query(Long.class)
                .single();
    }

    private long overlappingSubmissionUsage(long sourceId, long targetId) {
        return jdbcClient.sql("""
                SELECT count(*)
                FROM submission_categories source
                JOIN submission_categories target
                  ON target.submission_id = source.submission_id
                WHERE source.category_id = :sourceId
                  AND target.category_id = :targetId
                """)
                .param("sourceId", sourceId)
                .param("targetId", targetId)
                .query(Long.class)
                .single();
    }

    private static CategoryLink categoryLink(String type) {
        return switch (type) {
            case "song" -> new CategoryLink("song_categories", "song_id");
            case "artist" -> new CategoryLink("artist_categories", "artist_id");
            default -> throw new IllegalArgumentException("Unsupported category type: " + type);
        };
    }

    private record CategoryLink(String table, String ownerColumn) {
    }
}
