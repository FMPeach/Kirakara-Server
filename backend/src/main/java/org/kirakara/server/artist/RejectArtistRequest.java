package org.kirakara.server.artist;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record RejectArtistRequest(
        @NotBlank @Size(max = 2000) String message) {
}
