package org.kirakara.server.tag;

public record TagSuggestion(
        String id,
        String name,
        String status,
        String matchType,
        String matchedText) {
}
