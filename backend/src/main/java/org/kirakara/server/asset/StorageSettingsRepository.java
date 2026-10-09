package org.kirakara.server.asset;

import java.sql.Timestamp;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class StorageSettingsRepository {

    private final JdbcClient jdbcClient;

    StorageSettingsRepository(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    StorageSettings get() {
        return jdbcClient.sql("""
                SELECT active_mode, public_base_uri, local_public_base_uri,
                       s3_endpoint, s3_region, s3_bucket, s3_key_prefix,
                       s3_public_base_uri, s3_path_style, updated_at
                FROM storage_settings
                WHERE id = 1
                """)
                .query((resultSet, rowNumber) -> {
                    Timestamp updatedAt = resultSet.getTimestamp("updated_at");
                    return new StorageSettings(
                            StorageMode.valueOf(resultSet.getString("active_mode")),
                            resultSet.getString("public_base_uri"),
                            resultSet.getString("local_public_base_uri"),
                            resultSet.getString("s3_endpoint"),
                            resultSet.getString("s3_region"),
                            resultSet.getString("s3_bucket"),
                            resultSet.getString("s3_key_prefix"),
                            resultSet.getString("s3_public_base_uri"),
                            resultSet.getBoolean("s3_path_style"),
                            updatedAt.toInstant());
                })
                .single();
    }

    void update(StorageSettings settings, long actorId) {
        jdbcClient.sql("""
                UPDATE storage_settings
                SET active_mode = :activeMode,
                    public_base_uri = :publicBaseUri,
                    local_public_base_uri = :localPublicBaseUri,
                    s3_endpoint = :s3Endpoint,
                    s3_region = :s3Region,
                    s3_bucket = :s3Bucket,
                    s3_key_prefix = :s3KeyPrefix,
                    s3_public_base_uri = :s3PublicBaseUri,
                    s3_path_style = :s3PathStyle,
                    updated_by = :actorId,
                    updated_at = CURRENT_TIMESTAMP
                WHERE id = 1
                """)
                .param("activeMode", settings.activeMode().name())
                .param("publicBaseUri", settings.publicBaseUri())
                .param("localPublicBaseUri", settings.localPublicBaseUri())
                .param("s3Endpoint", settings.s3Endpoint())
                .param("s3Region", settings.s3Region())
                .param("s3Bucket", settings.s3Bucket())
                .param("s3KeyPrefix", settings.s3KeyPrefix())
                .param("s3PublicBaseUri", settings.s3PublicBaseUri())
                .param("s3PathStyle", settings.s3PathStyle())
                .param("actorId", actorId)
                .update();
    }
}
