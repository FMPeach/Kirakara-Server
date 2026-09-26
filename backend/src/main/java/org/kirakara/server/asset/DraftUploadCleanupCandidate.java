package org.kirakara.server.asset;

record DraftUploadCleanupCandidate(
        ManagedStorageObject object,
        long requestSubmissionId,
        long uploadSubmissionId,
        String publicUri,
        String uploadState,
        boolean submissionDeleted) {
}
