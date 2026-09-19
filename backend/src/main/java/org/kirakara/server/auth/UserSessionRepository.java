package org.kirakara.server.auth;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class UserSessionRepository {

    private final JdbcClient jdbcClient;

    public UserSessionRepository(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    public void create(long userId, String tokenHash, Instant expiresAt) {
        jdbcClient.sql("""
                INSERT INTO user_sessions (user_id, token_hash, expires_at)
                VALUES (:userId, :tokenHash, :expiresAt)
                """)
                .param("userId", userId)
                .param("tokenHash", tokenHash)
                .param("expiresAt", Timestamp.from(expiresAt))
                .update();
    }

    public Optional<SessionRecord> findActive(String tokenHash) {
        return jdbcClient.sql("""
                SELECT us.user_id, us.expires_at
                FROM user_sessions us
                JOIN app_users u ON u.id = us.user_id
                WHERE us.token_hash = :tokenHash
                  AND us.expires_at > CURRENT_TIMESTAMP
                  AND u.status = 'ACTIVE'
                """)
                .param("tokenHash", tokenHash)
                .query((resultSet, rowNumber) -> new SessionRecord(
                        resultSet.getLong("user_id"),
                        resultSet.getTimestamp("expires_at").toInstant()))
                .optional();
    }

    public void touch(String tokenHash) {
        jdbcClient.sql("""
                UPDATE user_sessions
                SET last_seen_at = CURRENT_TIMESTAMP
                WHERE token_hash = :tokenHash
                  AND last_seen_at < CURRENT_TIMESTAMP - INTERVAL '5 minutes'
                """)
                .param("tokenHash", tokenHash)
                .update();
    }

    public void deleteByHash(String tokenHash) {
        jdbcClient.sql("DELETE FROM user_sessions WHERE token_hash = :tokenHash")
                .param("tokenHash", tokenHash)
                .update();
    }

    public void deleteByUserId(long userId) {
        jdbcClient.sql("DELETE FROM user_sessions WHERE user_id = :userId")
                .param("userId", userId)
                .update();
    }

    public void deleteExpired() {
        jdbcClient.sql("DELETE FROM user_sessions WHERE expires_at <= CURRENT_TIMESTAMP")
                .update();
    }

    public record SessionRecord(long userId, Instant expiresAt) {
    }
}
