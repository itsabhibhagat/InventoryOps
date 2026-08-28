package com.InventoryOps.employees.client;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.util.UUID;

/**
 * Internal service-to-service client for Auth Service (Section 5/8). Calls {@code /internal/v1/...}
 * routes only, authenticated with a service credential distinct from user tokens.
 */
@Component
public class AuthServiceClient {

    private final RestClient restClient;

    public AuthServiceClient(RestClient.Builder builder,
                             @Value("${app.auth-service.base-url:http://localhost:8084}") String baseUrl,
                             @Value("${app.auth-service.internal-service-token:dev-internal-token}") String internalToken) {
        this.restClient = builder
                .baseUrl(baseUrl)
                .defaultHeader("Authorization", "Bearer " + internalToken)
                .build();
    }

    public ServiceConfigResponse getServiceConfig(UUID organizationId) {
        return restClient.get()
                .uri("/internal/v1/organizations/{orgId}/service-config", organizationId)
                .retrieve()
                .body(ServiceConfigResponse.class);
    }
}
