package org.kirakara.server.submission;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;

public record SubmissionArtistInput(
        @NotBlank @Pattern(regexp = "[1-9][0-9]*") String artistId,
        @NotBlank @Size(max = 64) String role,
        boolean display,
        @NotNull SubmissionMatchSource matchSource,
        @DecimalMin("0.0") @DecimalMax("1.0") BigDecimal matchScore) {
}
