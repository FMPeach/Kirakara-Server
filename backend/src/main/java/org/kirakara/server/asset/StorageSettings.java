package org.kirakara.server.asset;

import java.time.Instant;

record StorageSettings(
        StorageMode activeMode,
        String publicBaseUri,
        String localPublicBaseUri,
        String s3Endpoint,
        String s3Region,
        String s3Bucket,
        String s3KeyPrefix,
        String s3PublicBaseUri,
        boolean s3PathStyle,
        Instant updatedAt) {
}
