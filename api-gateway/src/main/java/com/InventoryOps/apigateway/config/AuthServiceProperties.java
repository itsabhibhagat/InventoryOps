package com.InventoryOps.apigateway.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** Binds {@code app.auth-service.*} — see application.yml. */
@ConfigurationProperties(prefix = "app.auth-service")
public record AuthServiceProperties(String baseUrl, int connectTimeoutMs, int readTimeoutMs) {
}
