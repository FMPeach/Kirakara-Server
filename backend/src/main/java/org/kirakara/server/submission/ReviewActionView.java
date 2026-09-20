package org.kirakara.server.submission;

import java.time.Instant;

public record ReviewActionView(
        String id,
        String reviewerId,
        String reviewerName,
        String action,
        String message,
        Instant createdAt) {
}
