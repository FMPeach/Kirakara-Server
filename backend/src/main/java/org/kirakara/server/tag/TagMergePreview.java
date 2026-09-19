package org.kirakara.server.tag;

public record TagMergePreview(
        TagView source,
        TagView target,
        long sourceSongCount,
        long targetSongCount,
        long overlappingSongCount,
        long movedSongCount) {
}
