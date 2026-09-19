package org.kirakara.server.submission;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record SubmissionTagInput(
        @NotBlank @Pattern(regexp = "[1-9][0-9]*") String tagId,
        @NotBlank
                @Size(max = 100)
                @Pattern(regexp = "^[^\\p{Cc}]*$", message = "标签不能包含控制字符")
                String submittedText,
        @NotNull SubmissionTagResolution resolution) {
}
