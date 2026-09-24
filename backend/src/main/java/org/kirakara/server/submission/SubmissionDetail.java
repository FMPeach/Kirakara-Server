package org.kirakara.server.submission;

import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import java.util.List;

public record SubmissionDetail(
        SubmissionSummary submission,
        List<ArtistRef> artists,
        List<CategoryRef> categories,
        List<TagRef> tags,
        List<String> searchHints,
        List<FileRef> files,
        SubmissionValidation validation) {

    public SubmissionDetail {
        artists = List.copyOf(artists);
        categories = List.copyOf(categories);
        tags = List.copyOf(tags);
        searchHints = List.copyOf(searchHints);
        files = List.copyOf(files);
    }

    @Schema(name = "SubmissionArtistView")
    public record ArtistRef(
            String id,
            String name,
            String status,
            String role,
            boolean display,
            int order,
            String matchSource,
            BigDecimal matchScore) {
    }

    @Schema(name = "SubmissionCategoryView")
    public record CategoryRef(String id, String name, String status) {
    }

    @Schema(name = "SubmissionTagView")
    public record TagRef(
            String id,
            String name,
            String status,
            String submittedText,
            String resolution,
            int order) {
    }

    @Schema(name = "SubmissionFileView")
    public record FileRef(
            String id,
            String type,
            String provider,
            String uri,
            String originalFilename,
            String mimeType,
            long size,
            String sha256,
            String state) {
    }
}
