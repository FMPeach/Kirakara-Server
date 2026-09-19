package org.kirakara.server.publication;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class CatalogStateRepository {

    private final JdbcClient jdbcClient;

    public CatalogStateRepository(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    public void markDirty() {
        jdbcClient.sql("""
                UPDATE catalog_state
                SET dirty_at = CURRENT_TIMESTAMP
                WHERE id = 1
                """).update();
    }
}
