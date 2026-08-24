package com.InventoryOps.apigateway.client;

import java.util.List;

/** Mirrors auth-service's {@code AuthDtos.GatewayContextResponse}. */
public record GatewayContext(String userId, String organizationId, List<String> roles, List<String> permissions) {
}
