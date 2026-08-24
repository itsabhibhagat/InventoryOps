package com.InventoryOps.authservice.dto;

import java.util.Map;
import java.util.UUID;

/**
 * Response shape of {@code GET /internal/v1/organizations/{orgId}/service-config} (Section 5).
 * MUST match inventory-service's {@code ServiceConfigResponse} exactly (same field names/types) —
 * that's the contract every business service's {@code AuthServiceClient} was already built against.
 */
public record ServiceConfigResponse(UUID organizationId, Map<String, String> services, int version) {
}
