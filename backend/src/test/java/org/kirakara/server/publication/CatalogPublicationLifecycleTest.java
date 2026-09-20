package org.kirakara.server.publication;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import org.junit.jupiter.api.Test;

class CatalogPublicationLifecycleTest {

    @Test
    void schedulesCommittedChangesAndRetriesDirtyStateOnStartup() {
        CatalogStateRepository repository = mock(CatalogStateRepository.class);
        CatalogPublicationCoordinator coordinator = mock(CatalogPublicationCoordinator.class);
        PublicationProperties properties = new PublicationProperties();
        CatalogPublicationLifecycle lifecycle = new CatalogPublicationLifecycle(
                repository,
                coordinator,
                properties);
        Instant dirtyAt = Instant.parse("2026-09-20T00:00:01Z");
        when(repository.get()).thenReturn(new CatalogState(
                dirtyAt,
                dirtyAt.minusSeconds(1),
                "previous failure"));

        lifecycle.afterCatalogChanged(new CatalogDirtyEvent());
        lifecycle.retryDirtyCatalogOnStartup();

        verify(coordinator, org.mockito.Mockito.times(2)).requestRebuild();
    }

    @Test
    void leavesCleanStateAloneAndHonorsDisabledAutomation() {
        CatalogStateRepository repository = mock(CatalogStateRepository.class);
        CatalogPublicationCoordinator coordinator = mock(CatalogPublicationCoordinator.class);
        PublicationProperties properties = new PublicationProperties();
        properties.setAutoPublish(false);
        properties.setRetryOnStartup(false);
        CatalogPublicationLifecycle lifecycle = new CatalogPublicationLifecycle(
                repository,
                coordinator,
                properties);

        lifecycle.afterCatalogChanged(new CatalogDirtyEvent());
        lifecycle.retryDirtyCatalogOnStartup();

        verify(repository, never()).get();
        verify(coordinator, never()).requestRebuild();
    }
}
