package org.kirakara.server.asset;

import java.util.UUID;

record ManagedStorageObject(
        UUID uploadSessionId,
        StorageMode storageMode,
        String s3Endpoint,
        String s3Region,
        String s3Bucket,
        Boolean s3PathStyle,
        String objectKey) {
}
