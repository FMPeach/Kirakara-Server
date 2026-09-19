package org.kirakara.server.audit;

import java.sql.Timestamp;
import java.util.List;
import org.kirakara.server.common.api.PageResponse;
import org.kirakara.server.common.text.SearchNormalizer;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class AuditLogRepository {

    private final JdbcClient jdbcClient;

    public AuditLogRepository(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    public void insert(
            long actorUserId,
            String action,
            String entityType,
            long entityId,
            String summary) {
        jdbcClient.sql("""
                INSERT INTO audit_logs (
                    actor_user_id, action, entity_type, entity_id, summary
                ) VALUES (
                    :actorUserId, :action, :entityType, :entityId, :summary
                )
                """)
                .param("actorUserId", actorUserId)
                .param("action", action)
                .param("entityType", entityType)
                .param("entityId", entityId)
                .param("summary", summary)
                .update();
    }

    public PageResponse<AuditLogView> findPage(
            String query,
            String action,
            String entityType,
            int page,
            int pageSize) {
        boolean searching = query != null && !query.isBlank();
        boolean filteringAction = action != null && !action.isBlank();
        boolean filteringEntityType = entityType != null && !entityType.isBlank();
        StringBuilder where = new StringBuilder(" WHERE 1 = 1\n");
        if (searching) {
            where.append("""
                     AND (
                         lower(al.summary) LIKE :pattern ESCAPE '\\'
                         OR lower(COALESCE(u.username, '')) LIKE :pattern ESCAPE '\\'
                         OR lower(COALESCE(u.display_name, '')) LIKE :pattern ESCAPE '\\'
                     )
                    """);
        }
        if (filteringAction) {
            where.append(" AND al.action = :action\n");
        }
        if (filteringEntityType) {
            where.append(" AND al.entity_type = :entityType\n");
        }

        JdbcClient.StatementSpec count = jdbcClient.sql("""
                SELECT count(*)
                FROM audit_logs al
                LEFT JOIN app_users u ON u.id = al.actor_user_id
                """ + where);
        JdbcClient.StatementSpec rows = jdbcClient.sql("""
                SELECT al.id, al.actor_user_id, u.username, u.display_name,
                       al.action, al.entity_type, al.entity_id,
                       al.summary, al.created_at
                FROM audit_logs al
                LEFT JOIN app_users u ON u.id = al.actor_user_id
                """ + where + """
                ORDER BY al.created_at DESC, al.id DESC
                LIMIT :limit OFFSET :offset
                """);
        if (searching) {
            String pattern = SearchNormalizer.containsPattern(query);
            count = count.param("pattern", pattern);
            rows = rows.param("pattern", pattern);
        }
        if (filteringAction) {
            count = count.param("action", action);
            rows = rows.param("action", action);
        }
        if (filteringEntityType) {
            count = count.param("entityType", entityType);
            rows = rows.param("entityType", entityType);
        }

        long total = count.query(Long.class).single();
        List<AuditLogView> items = rows
                .param("limit", pageSize)
                .param("offset", (long) (page - 1) * pageSize)
                .query((resultSet, rowNumber) -> {
                    Long actorId = resultSet.getObject("actor_user_id", Long.class);
                    Timestamp createdAt = resultSet.getTimestamp("created_at");
                    return new AuditLogView(
                            Long.toString(resultSet.getLong("id")),
                            actorId == null ? null : actorId.toString(),
                            resultSet.getString("username"),
                            resultSet.getString("display_name"),
                            resultSet.getString("action"),
                            resultSet.getString("entity_type"),
                            Long.toString(resultSet.getLong("entity_id")),
                            resultSet.getString("summary"),
                            createdAt.toInstant());
                })
                .list();
        return new PageResponse<>(items, page, pageSize, total);
    }
}
