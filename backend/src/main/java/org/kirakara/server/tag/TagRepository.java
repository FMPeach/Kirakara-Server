package org.kirakara.server.tag;

import java.util.List;
import org.kirakara.server.common.api.PageResponse;
import org.kirakara.server.common.text.SearchNormalizer;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class TagRepository {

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
            where.append(" AND t.status = :status");
        }

        JdbcClient.StatementSpec count = jdbcClient.sql("SELECT count(*) FROM tags t" + where);
        JdbcClient.StatementSpec rows = jdbcClient.sql("""
                SELECT t.id, t.name, t.status, t.merged_into_id
                FROM tags t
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
                .query((resultSet, rowNumber) -> {
                    Long mergedIntoId = resultSet.getObject("merged_into_id", Long.class);
                    return new TagView(
                            Long.toString(resultSet.getLong("id")),
                            resultSet.getString("name"),
                            resultSet.getString("status"),
                            mergedIntoId == null ? null : mergedIntoId.toString());
                })
                .list();
        return new PageResponse<>(items, page, pageSize, total);
    }
}
