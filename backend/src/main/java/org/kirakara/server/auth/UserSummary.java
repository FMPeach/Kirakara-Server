package org.kirakara.server.auth;

import java.time.Instant;
import java.util.List;

public record UserSummary(
        String id,
        String username,
        String displayName,
        UserStatus status,
        List<Role> roles,
        Instant createdAt,
        Instant updatedAt) {

    public UserSummary {
        roles = List.copyOf(roles);
    }
}
