package org.kirakara.server.publication;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
@EnableConfigurationProperties(PublicationProperties.class)
public class PublicationConfiguration {

    @Bean(destroyMethod = "shutdown")
    ExecutorService catalogPublicationExecutor() {
        return Executors.newSingleThreadExecutor(
                Thread.ofPlatform().name("catalog-publication-", 0).factory());
    }
}
