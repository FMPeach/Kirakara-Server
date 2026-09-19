package org.kirakara.server.auth;

import static org.kirakara.server.common.jdbc.JdbcArrays.idStrings;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.kirakara.server.common.api.PageResponse;
import org.kirakara.server.common.text.SearchNormalizer;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class UserRepository {

    private static final String ROLE_ARRAY = """
            ARRAY(
                SELECT ur.role
                FROM user_roles ur
                WHERE ur.user_id = u.id
                ORDER BY CASE ur.role
                    WHEN 'SUBMITTER' THEN 1
                    WHEN 'REVIEWER' THEN 2
                    WHEN 'ADMIN' THEN 3
                    ELSE 99
                END
            ) AS roles
            """;

    private final JdbcClient jdbcClient;

    public UserRepository(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    public Optional<UserAccount> findByNormalizedUsername(String normalizedUsername) {
        return findOne("u.normalized_username = :value", normalizedUsername);
    }

    public Optional<UserAccount> findById(long id) {
        return findOne("u.id = :value", id);
    }

    public Optional<UserSummary> findSummaryById(long id) {
        return jdbcClient.sql("""
                SELECT u.id, u.username, u.display_name, u.status,
                       u.created_at, u.updated_at,
                """ + ROLE_ARRAY + """
                FROM app_users u
                WHERE u.id = :id
                """)
                .param("id", id)
                .query((resultSet, rowNumber) -> new UserSummary(
                        Long.toString(resultSet.getLong("id")),
                        resultSet.getString("username"),
                        resultSet.getString("display_name"),
                        UserStatus.valueOf(resultSet.getString("status")),
                        roleList(idStrings(resultSet, "roles")),
                        instant(resultSet.getTimestamp("created_at")),
                        instant(resultSet.getTimestamp("updated_at"))))
                .optional();
    }

    public PageResponse<UserSummary> findPage(
            String query, UserStatus status, int page, int pageSize) {
        boolean searching = query != null && !query.isBlank();
        StringBuilder where = new StringBuilder(" WHERE 1 = 1\n");
        if (searching) {
            where.append("""
                     AND (
                         u.normalized_username LIKE :pattern ESCAPE '\\'
                         OR lower(u.display_name) LIKE :pattern ESCAPE '\\'
                     )
                    """);
        }
        if (status != null) {
            where.append(" AND u.status = :status\n");
        }

        JdbcClient.StatementSpec count = jdbcClient.sql(
                "SELECT count(*) FROM app_users u" + where);
        JdbcClient.StatementSpec rows = jdbcClient.sql("""
                SELECT u.id, u.username, u.display_name, u.status,
                       u.created_at, u.updated_at,
                """ + ROLE_ARRAY + """
                FROM app_users u
                """ + where + """
                ORDER BY u.id
                LIMIT :limit OFFSET :offset
                """);
        if (searching) {
            String pattern = SearchNormalizer.containsPattern(query);
            count = count.param("pattern", pattern);
            rows = rows.param("pattern", pattern);
        }
        if (status != null) {
            count = count.param("status", status.name());
            rows = rows.param("status", status.name());
        }

        long total = count.query(Long.class).single();
        List<UserSummary> items = rows
                .param("limit", pageSize)
                .param("offset", (long) (page - 1) * pageSize)
                .query((resultSet, rowNumber) -> new UserSummary(
                        Long.toString(resultSet.getLong("id")),
                        resultSet.getString("username"),
                        resultSet.getString("display_name"),
                        UserStatus.valueOf(resultSet.getString("status")),
                        roleList(idStrings(resultSet, "roles")),
                        instant(resultSet.getTimestamp("created_at")),
                        instant(resultSet.getTimestamp("updated_at"))))
                .list();
        return new PageResponse<>(items, page, pageSize, total);
    }

    public long create(
            String username,
            String normalizedUsername,
            String passwordHash,
            String displayName,
            UserStatus status) {
        return jdbcClient.sql("""
                INSERT INTO app_users (
                    username, normalized_username, password_hash, display_name, status
                ) VALUES (
                    :username, :normalizedUsername, :passwordHash, :displayName, :status
                )
                RETURNING id
                """)
                .param("username", username)
                .param("normalizedUsername", normalizedUsername)
                .param("passwordHash", passwordHash)
                .param("displayName", displayName)
                .param("status", status.name())
                .query(Long.class)
                .single();
    }

    public void update(long id, String displayName, UserStatus status) {
        jdbcClient.sql("""
                UPDATE app_users
                SET display_name = :displayName,
                    status = :status,
                    updated_at = CURRENT_TIMESTAMP
                WHERE id = :id
                """)
                .param("id", id)
                .param("displayName", displayName)
                .param("status", status.name())
                .update();
    }

    public void updatePassword(long id, String passwordHash) {
        jdbcClient.sql("""
                UPDATE app_users
                SET password_hash = :passwordHash, updated_at = CURRENT_TIMESTAMP
                WHERE id = :id
                """)
                .param("id", id)
                .param("passwordHash", passwordHash)
                .update();
    }

    public void replaceRoles(long userId, Set<Role> roles) {
        jdbcClient.sql("DELETE FROM user_roles WHERE user_id = :userId")
                .param("userId", userId)
                .update();
        for (Role role : roles.stream().sorted().toList()) {
            jdbcClient.sql("""
                    INSERT INTO user_roles (user_id, role)
                    VALUES (:userId, :role)
                    """)
                    .param("userId", userId)
                    .param("role", role.name())
                    .update();
        }
    }

    public long countUsers() {
        return jdbcClient.sql("SELECT count(*) FROM app_users")
                .query(Long.class)
                .single();
    }

    public long countActiveAdmins() {
        return jdbcClient.sql("""
                SELECT count(*)
                FROM app_users u
                WHERE u.status = 'ACTIVE'
                  AND EXISTS (
                      SELECT 1 FROM user_roles ur
                      WHERE ur.user_id = u.id AND ur.role = 'ADMIN'
                  )
                """)
                .query(Long.class)
                .single();
    }

    private Optional<UserAccount> findOne(String predicate, Object value) {
        return jdbcClient.sql("""
                SELECT u.id, u.username, u.password_hash, u.display_name, u.status,
                """ + ROLE_ARRAY + """
                FROM app_users u
                WHERE 
                """ + predicate)
                .param("value", value)
                .query((resultSet, rowNumber) -> new UserAccount(
                        resultSet.getLong("id"),
                        resultSet.getString("username"),
                        resultSet.getString("password_hash"),
                        resultSet.getString("display_name"),
                        UserStatus.valueOf(resultSet.getString("status")),
                        roleSet(idStrings(resultSet, "roles"))))
                .optional();
    }

    private static Set<Role> roleSet(List<String> names) {
        EnumSet<Role> roles = EnumSet.noneOf(Role.class);
        names.stream().map(Role::valueOf).forEach(roles::add);
        return Set.copyOf(roles);
    }

    private static List<Role> roleList(List<String> names) {
        return roleSet(names).stream().sorted().toList();
    }

    private static Instant instant(Timestamp timestamp) {
        return timestamp.toInstant();
    }

    public record UserAccount(
            long id,
            String username,
            String passwordHash,
            String displayName,
            UserStatus status,
            Set<Role> roles) {

        public UserAccount {
            roles = Set.copyOf(roles);
        }

        public AuthenticatedUser principal() {
            return AuthenticatedUser.of(id, username, displayName, roles);
        }
    }
}
