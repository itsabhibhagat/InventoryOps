package com.InventoryOps.auditservice.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.servers.Server;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.List;

@Configuration
public class OpenApiConfig {

    @Bean
    public OpenAPI auditOpenAPI() {
        return new OpenAPI()
                .info(new Info()
                        .title("Audit & Logging Service API")
                        .description("Immutable business audit trail — architecture doc Section 15.")
                        .version("v1.0.0"))
                .servers(List.of(new Server().url("http://localhost:8086").description("Local Development Server")));
    }
}
