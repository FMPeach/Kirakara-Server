package org.kirakara.server.submission;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

public record SubmissionCreateRequest(
        @NotNull SubmissionType type,
        @Pattern(regexp = "[1-9][0-9]*") String targetSongId) {
}
