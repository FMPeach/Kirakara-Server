package org.kirakara.server.publication;

import java.time.Instant;

public record CatalogState(
        Instant dirtyAt,
        Instant lastPublishedAt,
        String lastError) {

    public boolean needsPublication() {
        return dirtyAt != null
                && (lastPublishedAt == null || dirtyAt.isAfter(lastPublishedAt));
    }
}
