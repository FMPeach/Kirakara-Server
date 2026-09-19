package org.kirakara.server.artist;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;

public record ArtistMutationRequest(
        @NotBlank
                @Size(max = 200)
                @Pattern(regexp = "^[^\\p{Cc}]*$", message = "名称不能包含控制字符")
                String name,
        @NotBlank @Size(max = 64) String type,
        @Size(max = 2000) String note,
        @Size(max = 2048) String avatarUri,
        @NotNull ArtistStatus status,
        @NotNull @Size(max = 100) List<@Valid ArtistAliasInput> aliases,
        @NotNull @Size(max = 100)
                List<@Pattern(regexp = "[1-9][0-9]*") String> categoryIds) {

    public ArtistMutationRequest {
        aliases = aliases == null ? List.of() : List.copyOf(aliases);
        categoryIds = categoryIds == null ? List.of() : List.copyOf(categoryIds);
    }
}
