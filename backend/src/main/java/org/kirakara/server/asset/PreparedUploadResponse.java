package org.kirakara.server.asset;

import java.time.Instant;
import java.util.Map;

public record PreparedUploadResponse(
        String uploadId,
        AssetType assetType,
        String provider,
        String method,
        String uploadUrl,
        UploadTransferMode transferMode,
        Long chunkSize,
        Map<String, String> headers,
        Instant expiresAt) {

    public PreparedUploadResponse {
        headers = Map.copyOf(headers);
    }
}
