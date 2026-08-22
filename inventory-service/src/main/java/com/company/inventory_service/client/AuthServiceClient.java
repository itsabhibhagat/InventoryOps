package com.company.inventory_service.client;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.http.client.ClientHttpRequestFactoryBuilder;
import org.springframework.boot.http.client.ClientHttpRequestFactorySettings;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.time.Duration;
import java.util.UUID;

/**
 * Internal service-to-service client for Auth Service (architecture doc Section 5/8). Calls
 * {@code /internal/v1/...} routes only, authenticated with a service credential distinct from user
 * tokens, never exposed through the public gateway (Section 8, Section 24).
 *
 * <p>Explicit connect/read timeouts (rather than framework defaults, which can be unbounded) so a
 * slow or hanging Auth Service can't hold a request thread open indefinitely — {@link
 * com.company.inventory_service.security.ServiceStatusGuard} is on the hot path of every
 * permission-checked request.
 */
@Component
public class AuthServiceClient {

    private final RestClient restClient;

    public AuthServiceClient(RestClient.Builder builder,
                              @Value("${app.auth-service.base-url}") String baseUrl,
                              @Value("${app.auth-service.internal-service-token}") String internalToken,
                              @Value("${app.auth-service.connect-timeout-ms:2000}") long connectTimeoutMs,
                              @Value("${app.auth-service.read-timeout-ms:3000}") long readTimeoutMs) {
        ClientHttpRequestFactorySettings settings = ClientHttpRequestFactorySettings.defaults()
                .withConnectTimeout(Duration.ofMillis(connectTimeoutMs))
                .withReadTimeout(Duration.ofMillis(readTimeoutMs));
        this.restClient = builder
                .baseUrl(baseUrl)
                .requestFactory(ClientHttpRequestFactoryBuilder.detect().build(settings))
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
