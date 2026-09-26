package org.kirakara.server.asset;

import java.util.List;
import java.util.UUID;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class DraftUploadCleanupWorker {

    private static final int MAX_ERROR_LENGTH = 1000;

    private final DraftUploadCleanupRepository repository;
    private final DraftUploadCleanupProperties properties;
    private final DraftUploadCleanupService cleanupService;

    public DraftUploadCleanupWorker(
            DraftUploadCleanupRepository repository,
            DraftUploadCleanupProperties properties,
            DraftUploadCleanupService cleanupService) {
        this.repository = repository;
        this.properties = properties;
        this.cleanupService = cleanupService;
    }

    @Scheduled(
            initialDelayString = "${kirakara.storage.draft-cleanup.initial-delay:1m}",
            fixedDelayString = "${kirakara.storage.draft-cleanup.interval:1m}")
    public void scheduledCleanup() {
        purgeDueUploads();
    }

    public int purgeDueUploads() {
        repository.enqueueMissing();
        int batchSize = Math.max(1, Math.min(properties.getBatchSize(), 100));
        List<UUID> uploadSessionIds = repository.claimDue(
                batchSize,
                properties.getGracePeriod(),
                properties.getProcessingLease());
        int completed = 0;
        for (UUID uploadSessionId : uploadSessionIds) {
            try {
                if (cleanupService.purgeClaimed(uploadSessionId)) {
                    completed++;
                }
            } catch (RuntimeException exception) {
                repository.fail(uploadSessionId, safeMessage(exception));
            }
        }
        return completed;
    }

    private static String safeMessage(RuntimeException exception) {
        String message = exception.getMessage();
        String value = exception.getClass().getSimpleName()
                + (message == null || message.isBlank() ? "" : ": " + message);
        return value.length() <= MAX_ERROR_LENGTH
                ? value
                : value.substring(0, MAX_ERROR_LENGTH);
    }
}
