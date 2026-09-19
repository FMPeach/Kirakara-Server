package org.kirakara.server.tag;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

public record TagMergeRequest(
        @NotBlank @Pattern(regexp = "[1-9][0-9]*") String targetId) {
}
