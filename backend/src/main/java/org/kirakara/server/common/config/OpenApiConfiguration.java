package org.kirakara.server.common.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.servers.Server;
import java.util.List;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
public class OpenApiConfiguration {

    @Bean
    OpenAPI kirakaraOpenApi() {
        return new OpenAPI()
                .servers(List.of(new Server().url("/").description("同源管理 API")))
                .info(new Info()
                        .title("Kirakara Server Management API")
                        .description("管理、投稿、审核与固定静态曲库发布接口")
                        .version("v1"));
    }
}
