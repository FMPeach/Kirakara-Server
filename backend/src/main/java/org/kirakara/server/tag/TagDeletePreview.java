package org.kirakara.server.tag;

public record TagDeletePreview(
        TagView tag,
        long songCount,
        long submissionCount,
        long mergedSourceCount) {
}
