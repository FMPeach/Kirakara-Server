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
            where.append(" AND lower(name) LIKE :pattern ESCAPE '\\'");
        }
        if (filteringType) {
            where.append(" AND type = :type");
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
}
