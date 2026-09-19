package org.kirakara.server.auth;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record ResetPasswordRequest(
        @NotBlank @Size(min = 10, max = 256)
                @Schema(format = "password", accessMode = Schema.AccessMode.WRITE_ONLY)
                String password) {
}
