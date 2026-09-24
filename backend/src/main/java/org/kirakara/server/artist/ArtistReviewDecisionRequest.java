package org.kirakara.server.artist;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record ArtistReviewDecisionRequest(
        @NotBlank
                @Size(max = 200)
                @Pattern(regexp = "^[^\\p{Cc}]*$", message = "名称不能包含控制字符")
                String name,
        @NotBlank @Size(max = 64) String type,
        @Size(max = 2000) String note,
        @Size(max = 2000) String message) {
}
