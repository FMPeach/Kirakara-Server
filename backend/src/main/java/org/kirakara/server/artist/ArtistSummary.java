package org.kirakara.server.artist;

import java.util.List;

public record ArtistSummary(
        String id,
        String name,
        String type,
        String note,
        String avatarUri,
        String status,
        List<String> categoryIds) {

    public ArtistSummary {
        categoryIds = categoryIds == null ? List.of() : List.copyOf(categoryIds);
    }
}
