package org.kirakara.server.song;

public record SongSummary(
        String id,
        String title,
        String artistLine,
        String primaryArtistId,
        String coverColor,
        String status,
        long playCount,
        SongDeletionView deletion) {
}
