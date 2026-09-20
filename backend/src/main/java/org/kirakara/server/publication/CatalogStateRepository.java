package org.kirakara.server.publication;

import java.sql.Timestamp;
import java.time.Instant;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class CatalogStateRepository {

    private final JdbcClient jdbcClient;
    private final ApplicationEventPublisher eventPublisher;

    public CatalogStateRepository(
            JdbcClient jdbcClient,
            ApplicationEventPublisher eventPublisher) {
        this.jdbcClient = jdbcClient;
        this.eventPublisher = eventPublisher;
    }

    public void markDirty() {
        jdbcClient.sql("""
                UPDATE catalog_state
                SET dirty_at = clock_timestamp()
                WHERE id = 1
                """).update();
        eventPublisher.publishEvent(new CatalogDirtyEvent());
    }

    public CatalogState get() {
        return jdbcClient.sql("""
                SELECT dirty_at, last_published_at, last_error
                FROM catalog_state
                WHERE id = 1
                """)
                .query((resultSet, rowNumber) -> new CatalogState(
                        instant(resultSet.getTimestamp("dirty_at")),
                        instant(resultSet.getTimestamp("last_published_at")),
                        resultSet.getString("last_error")))
                .single();
    }

    public Instant transactionTimestamp() {
        return jdbcClient.sql("SELECT transaction_timestamp()")
                .query(Timestamp.class)
                .single()
                .toInstant();
    }

    public boolean markPublished(Instant capturedDirtyAt, Instant snapshotAt) {
        JdbcClient.StatementSpec statement;
        if (capturedDirtyAt == null) {
            statement = jdbcClient.sql("""
                    UPDATE catalog_state
                    SET last_published_at = :snapshotAt,
                        last_error = NULL
                    WHERE id = 1 AND dirty_at IS NULL
                    """);
        } else {
            statement = jdbcClient.sql("""
                    UPDATE catalog_state
                    SET last_published_at = :snapshotAt,
                        last_error = NULL
                    WHERE id = 1 AND dirty_at = :capturedDirtyAt
                    """)
                    .param("capturedDirtyAt", Timestamp.from(capturedDirtyAt));
        }
        return statement
                .param("snapshotAt", Timestamp.from(snapshotAt))
                .update() == 1;
    }

    public void recordFailure(String message) {
        jdbcClient.sql("""
                UPDATE catalog_state
                SET dirty_at = COALESCE(dirty_at, CURRENT_TIMESTAMP),
                    last_error = :message
                WHERE id = 1
                """)
                .param("message", message)
                .update();
    }

    private static Instant instant(Timestamp value) {
        return value == null ? null : value.toInstant();
    }
}
