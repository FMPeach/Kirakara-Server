package org.kirakara.server.category;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

public record CategoryMergeRequest(
        @NotBlank @Pattern(regexp = "[1-9][0-9]*") String targetId) {
}
