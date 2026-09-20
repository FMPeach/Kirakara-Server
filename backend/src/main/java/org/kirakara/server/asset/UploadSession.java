package org.kirakara.server.asset;

import java.time.Instant;
import java.util.UUID;

record UploadSession(
        UUID id,
        long submissionId,
        long submitterId,
        AssetType assetType,
        StorageMode storageMode,
        String provider,
        String s3Endpoint,
        String s3Region,
        String s3Bucket,
        Boolean s3PathStyle,
        String objectKey,
        String publicUri,
        String originalFilename,
        String mimeType,
        long expectedSize,
        Long actualSize,
        String sha256,
        String state,
        String submissionStatus,
        Instant expiresAt) {

    boolean expired(Instant now) {
        return !expiresAt.isAfter(now);
    }
}
