package org.kirakara.server.auth;

import java.util.List;

public record CurrentUserResponse(
        String id,
        String username,
        String displayName,
        List<Role> roles) {

    public CurrentUserResponse {
        roles = List.copyOf(roles);
    }

    public static CurrentUserResponse from(AuthenticatedUser user) {
        return new CurrentUserResponse(
                Long.toString(user.id()),
                user.username(),
                user.displayName(),
                Role.sorted(user.effectiveRoles()));
    }
}
