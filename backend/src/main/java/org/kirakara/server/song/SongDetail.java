package org.kirakara.server.song;

import java.util.List;

public record SongDetail(
        String id,
        String title,
        String artistLine,
        String primaryArtistId,
        String coverColor,
        String status,
        String currentRevisionId,
        long playCount,
        SongDeletionView deletion,
        List<ArtistRef> artistRefs,
        List<Credit> credits,
        List<String> categoryIds,
        List<String> workIds,
        List<String> tags,
        List<String> searchHints,
        List<Asset> assets) {

    public SongDetail {
        artistRefs = copy(artistRefs);
        credits = copy(credits);
        categoryIds = copy(categoryIds);
        workIds = copy(workIds);
        tags = copy(tags);
        searchHints = copy(searchHints);
        assets = copy(assets);
    }

    private static <T> List<T> copy(List<T> values) {
        return values == null ? List.of() : List.copyOf(values);
    }

    public record ArtistRef(String id, String role, boolean display, int order) {
    }

    public record Credit(
            String name,
            String role,
            String entityId,
            boolean display,
            int order) {
    }

    public record Asset(
            String id,
            String type,
            String uri,
            int version,
            String mimeType,
            long size,
            String hash,
            String state) {
    }
}
