package org.kirakara.server.submission;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;

public record SubmissionReviewUpdateRequest(
        @NotNull
                @Size(max = 200)
                @Pattern(regexp = "^[^\\p{Cc}]*$", message = "标题不能包含控制字符")
                String title,
        @NotNull
                @Size(max = 500)
                @Pattern(regexp = "^[^\\p{Cc}]*$", message = "外显歌手不能包含控制字符")
                String artistLine,
        @Pattern(regexp = "[1-9][0-9]*") String primaryArtistId,
        @Pattern(regexp = "[0-9A-Fa-f]{6}") String coverColor,
        @Size(max = 2000) String reviewerMessage,
        @NotNull @Size(max = SubmissionLimits.MAX_ARTISTS)
                List<@Valid SubmissionArtistInput> artists,
        @NotNull @Size(max = SubmissionLimits.MAX_CATEGORIES)
                List<@Pattern(regexp = "[1-9][0-9]*") String> categoryIds,
        @NotNull @Size(max = SubmissionLimits.MAX_TAGS)
                List<@Valid SubmissionTagInput> tags,
        @NotNull @Size(max = SubmissionLimits.MAX_SEARCH_HINTS)
                List<
                                @Size(max = 200)
                                @Pattern(
                                        regexp = "^[^\\p{Cc}]*$",
                                        message = "搜索提示不能包含控制字符")
                                String>
                        searchHints) {

    public SubmissionReviewUpdateRequest {
        artists = artists == null ? List.of() : List.copyOf(artists);
        categoryIds = categoryIds == null ? List.of() : List.copyOf(categoryIds);
        tags = tags == null ? List.of() : List.copyOf(tags);
        searchHints = searchHints == null ? List.of() : List.copyOf(searchHints);
    }
}
