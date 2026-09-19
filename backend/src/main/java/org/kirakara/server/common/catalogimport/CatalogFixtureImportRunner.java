package org.kirakara.server.common.catalogimport;

import java.nio.file.Path;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(
        name = "kirakara.catalog-import.enabled",
        havingValue = "true")
public class CatalogFixtureImportRunner implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(CatalogFixtureImportRunner.class);

    private final CatalogFixtureImportService importService;
    private final String source;

    public CatalogFixtureImportRunner(
            CatalogFixtureImportService importService,
            @Value("${kirakara.catalog-import.source:}") String source) {
        this.importService = importService;
        this.source = source;
    }

    @Override
    public void run(ApplicationArguments arguments) {
        if (source == null || source.isBlank()) {
            throw new IllegalStateException(
                    "kirakara.catalog-import.source is required when catalog import is enabled");
        }
        CatalogFixtureImportService.ImportResult result =
                importService.importDirectory(Path.of(source));
        log.info(
                "Catalog fixture import complete: artists={}, categories={}, songs={}, tags={}, assets={}",
                result.artists(),
                result.categories(),
                result.songs(),
                result.totalTags(),
                result.assets());
    }
}
