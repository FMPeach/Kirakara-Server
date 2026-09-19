package org.kirakara.server.audit;

import java.time.Instant;

public record AuditLogView(
        String id,
        String actorUserId,
        String actorUsername,
        String actorDisplayName,
        String action,
        String entityType,
        String entityId,
        String summary,
        Instant createdAt) {
}
