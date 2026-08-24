package com.InventoryOps.apigateway.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.List;

/** Binds {@code app.gateway.*} — see application.yml for what each field means. */
@ConfigurationProperties(prefix = "app.gateway")
public record GatewayProperties(List<String> publicPathPrefixes) {

    public boolean isPublic(String path) {
        if (publicPathPrefixes == null) {
            return false;
        }
        return publicPathPrefixes.stream().anyMatch(path::startsWith);
    }
}
