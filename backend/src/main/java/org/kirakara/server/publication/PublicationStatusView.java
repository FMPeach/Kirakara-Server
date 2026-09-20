package org.kirakara.server.publication;

import java.time.Instant;
import java.util.List;

public record PublicationStatusView(
        boolean dirty,
        boolean publishing,
        boolean filesReady,
        Instant dirtyAt,
        Instant lastPublishedAt,
        String lastError,
        String publicBasePath,
        List<String> files,
        String rankingSource) {

    public PublicationStatusView {
        files = List.copyOf(files);
    }
}
