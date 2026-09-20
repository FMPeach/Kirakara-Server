package org.kirakara.server.asset;

import jakarta.validation.constraints.NotNull;
import java.util.UUID;

public record ConfirmUploadRequest(@NotNull UUID uploadId) {
}
