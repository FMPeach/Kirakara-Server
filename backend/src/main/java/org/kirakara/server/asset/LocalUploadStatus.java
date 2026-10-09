package org.kirakara.server.asset;

record LocalUploadStatus(
        long uploadedBytes,
        long totalBytes,
        boolean complete,
        long chunkSize) {
}
