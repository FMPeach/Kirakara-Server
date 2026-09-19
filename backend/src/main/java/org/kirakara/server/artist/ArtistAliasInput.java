package org.kirakara.server.artist;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record ArtistAliasInput(
        @NotBlank
                @Size(max = 200)
                @Pattern(regexp = "^[^\\p{Cc}]*$", message = "别名不能包含控制字符")
                String alias,
        @Size(max = 32) String language) {
}
