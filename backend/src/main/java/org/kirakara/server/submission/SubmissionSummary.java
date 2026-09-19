package org.kirakara.server.submission;

import java.time.Instant;

public record SubmissionSummary(
        String id,
        String submitterId,
        String submitterName,
        String targetSongId,
        String type,
        String title,
        String artistLine,
        String primaryArtistId,
        String coverColor,
        String status,
        String submitterMessage,
        Instant createdAt,
        Instant updatedAt,
        Instant submittedAt) {
}
