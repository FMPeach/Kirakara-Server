package org.kirakara.server.asset;

import java.nio.file.Path;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.CacheControl;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import org.springframework.web.servlet.resource.PathResourceResolver;

@Configuration(proxyBeanMethods = false)
class LocalMediaWebConfiguration implements WebMvcConfigurer {

    private final Path localRoot;

    LocalMediaWebConfiguration(StorageProperties properties) {
        this.localRoot = properties.getLocalRoot().toAbsolutePath().normalize();
    }

    @Override
    public void addResourceHandlers(ResourceHandlerRegistry registry) {
        registry.addResourceHandler("/api/manage/media/**")
                .addResourceLocations(localRoot.toUri().toString())
                .setCacheControl(CacheControl.noStore())
                .resourceChain(true)
                .addResolver(new PathResourceResolver());
    }
}
