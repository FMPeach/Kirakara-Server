package org.kirakara.server.asset;

import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
class ManagedStorageObjectRepository {

    private final JdbcClient jdbcClient;

    ManagedStorageObjectRepository(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    List<ManagedStorageObject> findDeletableForSong(long songId) {
        return jdbcClient.sql("""
                SELECT DISTINCT upload.id, upload.storage_mode,
                       upload.s3_endpoint, upload.s3_region,
                       upload.s3_bucket, upload.s3_path_style,
                       upload.object_key
                FROM upload_sessions upload
                JOIN asset_locations location
                  ON location.upload_session_id = upload.id
                JOIN assets asset ON asset.id = location.asset_id
                JOIN song_revisions revision ON revision.id = asset.song_revision_id
                WHERE revision.song_id = :songId
                  AND upload.state <> 'DELETED'
                  AND NOT EXISTS (
                      SELECT 1
                      FROM asset_locations other_location
                      JOIN assets other_asset ON other_asset.id = other_location.asset_id
                      JOIN song_revisions other_revision
                        ON other_revision.id = other_asset.song_revision_id
                      JOIN songs other_song ON other_song.id = other_revision.song_id
                      WHERE other_location.upload_session_id = upload.id
                        AND other_revision.song_id <> :songId
                        AND other_song.status <> 'DELETED'
                  )
                ORDER BY upload.id
                """)
                .param("songId", songId)
                .query((resultSet, rowNumber) -> new ManagedStorageObject(
                        resultSet.getObject("id", UUID.class),
                        StorageMode.valueOf(resultSet.getString("storage_mode")),
                        resultSet.getString("s3_endpoint"),
                        resultSet.getString("s3_region"),
                        resultSet.getString("s3_bucket"),
                        resultSet.getObject("s3_path_style", Boolean.class),
                        resultSet.getString("object_key")))
                .list();
    }

    @Transactional
    void markDeleted(List<UUID> uploadSessionIds) {
        for (UUID id : uploadSessionIds) {
            jdbcClient.sql("""
                    UPDATE upload_sessions
                    SET state = 'DELETED', deleted_at = CURRENT_TIMESTAMP
                    WHERE id = :id AND state <> 'DELETED'
                    """)
                    .param("id", id)
                    .update();
        }
    }
}
