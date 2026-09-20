package org.kirakara.server.publication;

import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

@Component
class CatalogPublicationLifecycle {

    private final CatalogStateRepository stateRepository;
    private final CatalogPublicationCoordinator coordinator;
    private final PublicationProperties properties;

    CatalogPublicationLifecycle(
            CatalogStateRepository stateRepository,
            CatalogPublicationCoordinator coordinator,
            PublicationProperties properties) {
        this.stateRepository = stateRepository;
        this.coordinator = coordinator;
        this.properties = properties;
    }

    @TransactionalEventListener(
            phase = TransactionPhase.AFTER_COMMIT,
            fallbackExecution = true)
    void afterCatalogChanged(CatalogDirtyEvent ignored) {
        if (properties.isAutoPublish()) {
            coordinator.requestRebuild();
        }
    }

    @EventListener(ApplicationReadyEvent.class)
    void retryDirtyCatalogOnStartup() {
        if (properties.isRetryOnStartup() && stateRepository.get().needsPublication()) {
            coordinator.requestRebuild();
        }
    }
}
