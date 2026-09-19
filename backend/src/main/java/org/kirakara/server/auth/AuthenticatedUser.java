package org.kirakara.server.auth;

import java.security.Principal;
import java.util.Collection;
import java.util.Set;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

public record AuthenticatedUser(
        long id,
        String username,
        String displayName,
        Set<Role> assignedRoles,
        Set<Role> effectiveRoles) implements Principal {

    public AuthenticatedUser {
        assignedRoles = Set.copyOf(assignedRoles);
        effectiveRoles = Set.copyOf(effectiveRoles);
    }

    public static AuthenticatedUser of(
            long id, String username, String displayName, Set<Role> assignedRoles) {
        return new AuthenticatedUser(
                id, username, displayName, assignedRoles, Role.effectiveRoles(assignedRoles));
    }

    @Override
    public String getName() {
        return username;
    }

    public Collection<? extends GrantedAuthority> authorities() {
        return effectiveRoles.stream()
                .map(role -> new SimpleGrantedAuthority("ROLE_" + role.name()))
                .toList();
    }
}
