package org.kirakara.server.category;

public record CategoryDeletePreview(
        CategoryView category,
        long usageCount,
        long submissionCount) {
}
