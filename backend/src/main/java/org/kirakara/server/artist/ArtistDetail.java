package org.kirakara.server.artist;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

public record ArtistDetail(ArtistSummary artist, List<Alias> aliases) {

    public ArtistDetail {
        aliases = aliases == null ? List.of() : List.copyOf(aliases);
    }

    @Schema(name = "ArtistAliasView")
    public record Alias(String id, String alias, String language) {
    }
}
