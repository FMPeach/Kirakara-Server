package org.kirakara.server.artist;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record PendingArtistRequest(
        @NotBlank
                @Size(max = 200)
                @Pattern(regexp = "^[^\\p{Cc}]*$", message = "名称不能包含控制字符")
                String name) {
}
