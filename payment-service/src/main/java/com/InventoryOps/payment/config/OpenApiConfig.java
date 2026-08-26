package com.InventoryOps.payment.config;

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
    public OpenAPI paymentOpenAPI() {
        return new OpenAPI()
            .info(new Info()
                .title("Payment Microservice API")
                .description("REST API for payment intents, Razorpay/NEFT/RTGS payouts, webhooks, refunds, and payment history in InventoryOps.")
                .version("v1.0.0")
                .contact(new Contact().name("InventoryOps Engineering Team").email("engineering@inventoryops.com"))
                .license(new License().name("Apache 2.0").url("https://springdoc.org")))
            .servers(List.of(new Server().url("http://localhost:8084").description("Local Development Server")));
    }
}
