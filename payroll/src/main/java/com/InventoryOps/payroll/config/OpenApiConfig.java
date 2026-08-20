package com.InventoryOps.payroll.config;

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
    public OpenAPI payrollOpenAPI() {
        return new OpenAPI()
                .info(new Info()
                        .title("Payroll & Salary Microservice API")
                        .description("REST API documentation for Salary Structure, Payroll Period calculations, approval workflows, payslip generation, and event ingestion in InventoryOps.")
                        .version("v1.0.0")
                        .contact(new Contact()
                                .name("InventoryOps Engineering Team")
                                .email("engineering@inventoryops.com"))
                        .license(new License().name("Apache 2.0").url("https://springdoc.org")))
                .servers(List.of(
                        new Server().url("http://localhost:8082").description("Local Development Server")
                ));
    }
}
