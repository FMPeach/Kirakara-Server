package org.kirakara.server.artist;

public record ArtistSongReference(
        String id,
        String title,
        String artistLine,
        String status,
        boolean primaryArtist,
        boolean relatedArtist,
        boolean credited) {
}
