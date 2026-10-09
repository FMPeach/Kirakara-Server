package org.kirakara.server.asset;

record LocalUploadWriteResult(
        long uploadedBytes,
        StoredObjectMetadata metadata) {

    boolean complete() {
        return metadata != null;
    }
}
