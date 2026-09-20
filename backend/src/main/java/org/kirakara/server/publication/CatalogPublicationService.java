package org.kirakara.server.publication;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

@Service
class CatalogPublicationService {

    private static final Logger log = LoggerFactory.getLogger(CatalogPublicationService.class);
    private static final int MAX_ERROR_LENGTH = 2000;

    private final CatalogProjectionService projectionService;
    private final CatalogFilePublisher filePublisher;
    private final CatalogStateRepository stateRepository;

    CatalogPublicationService(
            CatalogProjectionService projectionService,
            CatalogFilePublisher filePublisher,
            CatalogStateRepository stateRepository) {
        this.projectionService = projectionService;
        this.filePublisher = filePublisher;
        this.stateRepository = stateRepository;
    }

    boolean publish() {
        try {
            CatalogSnapshot snapshot = projectionService.capture();
            filePublisher.publish(snapshot.documents());
            boolean fullyCurrent = stateRepository.markPublished(
                    snapshot.capturedDirtyAt(),
                    snapshot.capturedAt());
            log.info(
                    "Published fixed catalog JSON: artists={}, categories={}, songs={}, rankings={}",
                    snapshot.documents().artists().size(),
                    snapshot.documents().categories().items().size(),
                    snapshot.documents().songs().size(),
                    snapshot.documents().rankings().size());
            if (!fullyCurrent) {
                log.info("Catalog changed during publication; another rebuild remains pending");
            }
            return true;
        } catch (RuntimeException exception) {
            String message = failureMessage(exception);
            try {
                stateRepository.recordFailure(message);
            } catch (RuntimeException stateFailure) {
                exception.addSuppressed(stateFailure);
            }
            log.error("Static catalog publication failed: {}", message, exception);
            return false;
        }
    }

    private static String failureMessage(Throwable failure) {
        Throwable root = failure;
        while (root.getCause() != null) {
            root = root.getCause();
        }
        String message = root.getMessage();
        if (message == null || message.isBlank()) {
            message = root.getClass().getSimpleName();
        }
        String combined = failure.getClass().getSimpleName() + ": " + message;
        return combined.length() <= MAX_ERROR_LENGTH
                ? combined
                : combined.substring(0, MAX_ERROR_LENGTH);
    }
}
