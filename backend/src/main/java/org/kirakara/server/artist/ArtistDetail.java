package org.kirakara.server.artist;

import java.util.List;

public record ArtistDetail(ArtistSummary artist, List<Alias> aliases) {

    public ArtistDetail {
        aliases = aliases == null ? List.of() : List.copyOf(aliases);
    }

    public record Alias(String id, String alias, String language) {
    }
}
