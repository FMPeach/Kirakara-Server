package org.kirakara.server;

import static org.assertj.core.api.Assertions.assertThat;

import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.MigrationInfo;
import org.flywaydb.core.api.output.MigrateResult;
import org.junit.jupiter.api.Test;

class MigrationSmokeIT {

    @Test
    void migratesAndValidatesAnEmptyPostgresqlDatabase() {
        String url = requiredProperty("test.database.url");
        String username = requiredProperty("test.database.username");
        String password = System.getProperty("test.database.password", "");

        Flyway flyway = Flyway.configure()
                .dataSource(url, username, password)
                .locations("classpath:db/migration")
                .validateMigrationNaming(true)
                .load();

        MigrateResult result = flyway.migrate();
        flyway.validate();
        MigrationInfo current = flyway.info().current();

        assertThat(result.success).isTrue();
        assertThat(current).isNotNull();
        assertThat(current.getVersion().getVersion()).isEqualTo("011");
    }

    private String requiredProperty(String name) {
        String value = System.getProperty(name);
        if (value == null || value.isBlank()) {
            throw new IllegalStateException(name + " is required by the migration-test profile");
        }
        return value;
    }
}
