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
        String reviewerMessage,
        String reviewerId,
        String reviewerName,
        String resultSongId,
        String publishedRevisionId,
        Instant createdAt,
        Instant updatedAt,
        Instant submittedAt,
        Instant reviewedAt) {
}
