package org.kirakara.server.category;

public record CategoryMergePreview(
        CategoryView source,
        CategoryView target,
        long sourceUsageCount,
        long targetUsageCount,
        long overlappingUsageCount,
        long movedUsageCount,
        long sourceSubmissionCount,
        long targetSubmissionCount,
        long overlappingSubmissionCount,
        long movedSubmissionCount) {
}
