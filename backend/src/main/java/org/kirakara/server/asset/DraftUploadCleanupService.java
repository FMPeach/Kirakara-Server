package org.kirakara.server.asset;

import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class DraftUploadCleanupService {

    private static final Set<String> SAFE_UPLOAD_STATES = Set.of(
            "PREPARED", "UPLOADING", "UPLOADED", "CONFIRMED", "FAILED", "EXPIRED");

    private final DraftUploadCleanupRepository repository;
    private final ManagedStorageObjectDeletionService storageDeletionService;

    public DraftUploadCleanupService(
            DraftUploadCleanupRepository repository,
            ManagedStorageObjectDeletionService storageDeletionService) {
        this.repository = repository;
        this.storageDeletionService = storageDeletionService;
    }

    @Transactional
    public void scheduleForDeletedSubmission(long submissionId) {
        repository.enqueueForSubmission(submissionId);
    }

    @Transactional
    public boolean purgeClaimed(UUID uploadSessionId) {
        DraftUploadCleanupCandidate candidate = repository.lockClaimed(uploadSessionId)
                .orElse(null);
        if (candidate == null) {
            return false;
        }
        if (candidate.uploadState().equals("DELETED")) {
            repository.complete(uploadSessionId);
            return true;
        }
        if (!candidate.submissionDeleted()) {
            repository.protect(uploadSessionId, "投稿记录仍处于有效状态");
            return false;
        }
        if (candidate.requestSubmissionId() != candidate.uploadSubmissionId()) {
            repository.protect(uploadSessionId, "清理请求与上传所属投稿不一致");
            return false;
        }
        if (!SAFE_UPLOAD_STATES.contains(candidate.uploadState())) {
            repository.protect(uploadSessionId, "上传会话仍可能处于写入状态");
            return false;
        }
        if (repository.hasCatalogOrForeignSubmissionReference(candidate)) {
            repository.protect(uploadSessionId, "上传对象仍被曲库或其他投稿引用");
            return false;
        }

        storageDeletionService.deleteObject(candidate.object());
        repository.complete(uploadSessionId);
        return true;
    }
}
