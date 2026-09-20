package org.kirakara.server.publication;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicBoolean;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

@Component
class CatalogPublicationCoordinator {

    private static final Logger log = LoggerFactory.getLogger(CatalogPublicationCoordinator.class);

    private final ExecutorService executor;
    private final CatalogPublicationService publicationService;
    private final AtomicBoolean active = new AtomicBoolean();
    private final AtomicBoolean rerunRequested = new AtomicBoolean();

    CatalogPublicationCoordinator(
            ExecutorService catalogPublicationExecutor,
            CatalogPublicationService publicationService) {
        this.executor = catalogPublicationExecutor;
        this.publicationService = publicationService;
    }

    void requestRebuild() {
        rerunRequested.set(true);
        startWorkerIfNeeded();
    }

    boolean isPublishing() {
        return active.get();
    }

    private void startWorkerIfNeeded() {
        if (!active.compareAndSet(false, true)) {
            return;
        }
        try {
            executor.execute(this::runLoop);
        } catch (RejectedExecutionException exception) {
            active.set(false);
            log.warn("Catalog publication request was rejected during shutdown");
        }
    }

    private void runLoop() {
        try {
            while (rerunRequested.getAndSet(false)) {
                if (!publicationService.publish()) {
                    rerunRequested.set(false);
                    break;
                }
            }
        } finally {
            active.set(false);
            if (rerunRequested.get()) {
                startWorkerIfNeeded();
            }
        }
    }
}
