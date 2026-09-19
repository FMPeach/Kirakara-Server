package org.kirakara.server.auth;

import java.util.EnumSet;
import java.util.List;
import java.util.Set;

public enum Role {
    SUBMITTER,
    REVIEWER,
    ADMIN;

    public static Set<Role> effectiveRoles(Set<Role> assignedRoles) {
        EnumSet<Role> effective = assignedRoles.isEmpty()
                ? EnumSet.noneOf(Role.class)
                : EnumSet.copyOf(assignedRoles);
        if (effective.contains(ADMIN)) {
            effective.add(REVIEWER);
        }
        if (effective.contains(REVIEWER)) {
            effective.add(SUBMITTER);
        }
        return Set.copyOf(effective);
    }

    public static List<Role> sorted(Set<Role> roles) {
        return roles.stream().sorted().toList();
    }
}
