package org.kirakara.server.category;

import java.util.List;
import org.kirakara.server.common.api.PageResponse;
import org.kirakara.server.common.text.SearchNormalizer;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class CategoryRepository {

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
                "SELECT count(*) FROM categories" + where);
        JdbcClient.StatementSpec rows = jdbcClient.sql("""
                SELECT id, type, name, note, sort_order, status
                FROM categories
                """ + where + """
                ORDER BY type, sort_order, id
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
                        resultSet.getString("status")))
                .list();
        return new PageResponse<>(items, page, pageSize, total);
    }
}
