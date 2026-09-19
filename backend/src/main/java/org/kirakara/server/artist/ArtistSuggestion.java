package org.kirakara.server.artist;

public record ArtistSuggestion(
        String id,
        String name,
        String type,
        String status,
        String matchType,
        String matchedText) {
}
