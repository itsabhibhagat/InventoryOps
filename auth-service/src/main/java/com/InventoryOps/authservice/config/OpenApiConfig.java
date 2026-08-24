package com.InventoryOps.authservice.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Contact;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.info.License;
import io.swagger.v3.oas.models.servers.Server;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.List;

@Configuration
public class OpenApiConfig {

    @Bean
    public OpenAPI authOpenAPI() {
        return new OpenAPI()
                .info(new Info()
                        .title("Auth / Identity Service API")
                        .description("Registration, login, tokens, RBAC, and Organization Service Configuration (architecture doc Section 8/5).")
                        .version("v1.0.0")
                        .contact(new Contact()
                                .name("InventoryOps Engineering Team")
                                .email("engineering@inventoryops.com"))
                        .license(new License().name("Apache 2.0").url("https://springdoc.org")))
                .servers(List.of(
                        new Server().url("http://localhost:8084").description("Local Development Server")
                ));
    }
}
