package org.kirakara.server.song;

import java.util.List;
import org.kirakara.server.asset.ManagedStorageObjectDeletionService;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class SongDeletionWorker {

    private static final int MAX_ERROR_LENGTH = 1000;

    private final SongDeletionRepository repository;
    private final SongDeletionProperties properties;
    private final ManagedStorageObjectDeletionService storageDeletionService;

    public SongDeletionWorker(
            SongDeletionRepository repository,
            SongDeletionProperties properties,
            ManagedStorageObjectDeletionService storageDeletionService) {
        this.repository = repository;
        this.properties = properties;
        this.storageDeletionService = storageDeletionService;
    }

    @Scheduled(
            initialDelayString = "${kirakara.song-deletion.cleanup-initial-delay:1m}",
            fixedDelayString = "${kirakara.song-deletion.cleanup-interval:1m}")
    public void scheduledPurge() {
        purgeDueSongs();
    }

    public int purgeDueSongs() {
        int batchSize = Math.max(1, Math.min(properties.getBatchSize(), 100));
        List<Long> songIds = repository.claimDue(batchSize, properties.getProcessingLease());
        int completed = 0;
        for (long songId : songIds) {
            try {
                storageDeletionService.deleteSongObjects(songId);
                repository.completePurge(songId);
                completed++;
            } catch (RuntimeException exception) {
                repository.fail(songId, safeMessage(exception));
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
