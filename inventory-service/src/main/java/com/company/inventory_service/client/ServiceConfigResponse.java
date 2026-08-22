package com.company.inventory_service.client;

import java.util.Map;
import java.util.UUID;

/** Response shape of Auth's GET /internal/v1/organizations/{orgId}/service-config (Section 5). */
public record ServiceConfigResponse(UUID organizationId, Map<String, String> services, int version) {
}
