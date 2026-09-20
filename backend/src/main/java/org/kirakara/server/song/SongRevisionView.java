package org.kirakara.server.song;

import java.time.Instant;
import java.util.List;

public record SongRevisionView(
        String id,
        String songId,
        int revisionNumber,
        String status,
        String note,
        String createdBy,
        String createdByName,
        String sourceSubmissionId,
        Instant createdAt,
        Instant publishedAt,
        boolean current,
        List<AssetView> assets) {

    public SongRevisionView {
        assets = List.copyOf(assets);
    }

    public record AssetView(
            String id,
            String type,
            int version,
            String mimeType,
            long size,
            String sha256,
            String state,
            List<LocationView> locations) {

        public AssetView {
            locations = List.copyOf(locations);
        }
    }

    public record LocationView(
            String id,
            String provider,
            String uri,
            int priority,
            boolean enabled) {
    }
}
