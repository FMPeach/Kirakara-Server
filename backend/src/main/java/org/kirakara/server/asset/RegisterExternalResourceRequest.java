package org.kirakara.server.asset;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record RegisterExternalResourceRequest(
        @NotBlank @Pattern(regexp = "[1-9][0-9]*") String submissionId,
        @NotNull AssetType assetType,
        @NotBlank @Size(max = 2000) String uri,
        @NotBlank @Size(max = 255) String originalFilename) {
}
