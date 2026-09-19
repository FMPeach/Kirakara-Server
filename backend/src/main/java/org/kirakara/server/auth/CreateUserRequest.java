package org.kirakara.server.auth;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.Set;

public record CreateUserRequest(
        @NotBlank
                @Size(min = 3, max = 64)
                @Pattern(regexp = "[A-Za-z0-9._-]+")
                String username,
        @NotBlank @Size(max = 100) String displayName,
        @NotBlank @Size(min = 10, max = 256)
                @Schema(format = "password", accessMode = Schema.AccessMode.WRITE_ONLY)
                String password,
        @NotEmpty Set<Role> roles) {

    public CreateUserRequest {
        roles = roles == null ? Set.of() : Set.copyOf(roles);
    }
}
