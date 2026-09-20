package org.kirakara.server.publication;

import java.time.Instant;

record CatalogSnapshot(
        Instant capturedAt,
        Instant capturedDirtyAt,
        CatalogDocuments documents) {
}
