package org.kirakara.server.category;

public record CategoryView(
        String id,
        String type,
        String name,
        String note,
        int order,
        String status,
        long usageCount) {
}
