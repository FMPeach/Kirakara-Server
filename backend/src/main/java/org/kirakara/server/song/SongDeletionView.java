package org.kirakara.server.song;

import java.time.Instant;

public record SongDeletionView(
        String state,
        Instant requestedAt,
        Instant purgeAfter,
        Instant purgedAt,
        int attemptCount,
        String lastError) {
}
