package org.kirakara.server.artist;

public record ArtistDeletePreview(
        String artistId,
        String artistName,
        long songCount,
        boolean deletable) {
}
