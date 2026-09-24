package org.kirakara.server.artist;

import java.time.Instant;

public record ArtistReviewSummary(
        String id,
        String artistId,
        String name,
        String type,
        String note,
        String artistStatus,
        String status,
        String submitterId,
        String submitterName,
        String reviewerId,
        String reviewerName,
        String reviewerMessage,
        Instant createdAt,
        Instant reviewedAt) {
}
