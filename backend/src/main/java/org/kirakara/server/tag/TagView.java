package org.kirakara.server.tag;

public record TagView(
        String id,
        String name,
        String status,
        String mergedIntoId,
        String mergedIntoName,
        long usageCount) {
}
