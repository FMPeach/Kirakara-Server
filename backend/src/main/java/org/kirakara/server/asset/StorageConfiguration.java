package org.kirakara.server.asset;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

@Configuration
@EnableConfigurationProperties({StorageProperties.class, DraftUploadCleanupProperties.class})
public class StorageConfiguration {
}
