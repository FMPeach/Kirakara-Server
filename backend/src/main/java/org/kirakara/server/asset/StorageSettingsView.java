package org.kirakara.server.asset;

import java.time.Instant;
import java.util.List;

public record StorageSettingsView(
        StorageMode activeMode,
        String localRoot,
        String publicBaseUri,
        String localPublicBaseUri,
        String s3Endpoint,
        String s3Region,
        String s3Bucket,
        String s3KeyPrefix,
        String s3PublicBaseUri,
        boolean s3PathStyle,
        boolean s3CredentialsConfigured,
        boolean activeReady,
        List<String> issues,
        Instant updatedAt) {

    public StorageSettingsView {
        issues = List.copyOf(issues);
    }
}
