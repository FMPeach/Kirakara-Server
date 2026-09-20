package org.kirakara.server.publication;

import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class PublicationStatusService {

    private final CatalogStateRepository stateRepository;
    private final CatalogFilePublisher filePublisher;
    private final CatalogPublicationCoordinator coordinator;

    PublicationStatusService(
            CatalogStateRepository stateRepository,
            CatalogFilePublisher filePublisher,
            CatalogPublicationCoordinator coordinator) {
        this.stateRepository = stateRepository;
        this.filePublisher = filePublisher;
        this.coordinator = coordinator;
    }

    @Transactional(readOnly = true)
    PublicationStatusView get() {
        CatalogState state = stateRepository.get();
        return new PublicationStatusView(
                state.needsPublication(),
                coordinator.isPublishing(),
                filePublisher.hasCompleteCatalog(),
                state.dirtyAt(),
                state.lastPublishedAt(),
                state.lastError(),
                "/catalog/",
                List.copyOf(CatalogFilePublisher.FILE_NAMES),
                "FIXED_SONG_STATS");
    }
}
