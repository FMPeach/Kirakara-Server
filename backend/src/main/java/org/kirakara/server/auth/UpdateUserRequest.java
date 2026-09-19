package org.kirakara.server.auth;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.Set;

public record UpdateUserRequest(
        @NotBlank @Size(max = 100) String displayName,
        @NotNull UserStatus status,
        @NotEmpty Set<Role> roles) {

    public UpdateUserRequest {
        roles = roles == null ? Set.of() : Set.copyOf(roles);
    }
}
