package org.kirakara.server.asset;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record StorageSettingsUpdateRequest(
        @NotNull StorageMode activeMode,
        @NotBlank @Size(max = 1000) String publicBaseUri,
        @Size(max = 1000) String localPublicBaseUri,
        @Size(max = 1000) String s3Endpoint,
        @Size(max = 64) String s3Region,
        @Size(max = 255) String s3Bucket,
        @Size(max = 500) String s3KeyPrefix,
        @Size(max = 1000) String s3PublicBaseUri,
        @NotNull Boolean s3PathStyle) {
}
