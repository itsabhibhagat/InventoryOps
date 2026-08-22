package com.company.inventory_service.tenant;

import java.util.Set;
import java.util.UUID;

/**
 * {@link TenantContext#set}/{@code clear} are package-private by design — production code should
 * never bind a TenantContext except via {@link TenantFilter}. This test-only helper lives in the
 * same package purely so unit tests can activate a context around a service call without touching
 * that visibility for production code.
 */
public final class TenantTestSupport {

    private TenantTestSupport() {
    }

    public static void activate(UUID organizationId, UUID userId, Set<String> permissions, Set<UUID> locationScope) {
        TenantContext.set(TenantContext.of(organizationId, userId, permissions, locationScope,
                "test-request", "test-correlation"));
    }

    public static void activate(UUID organizationId, UUID userId) {
        activate(organizationId, userId, Set.of(), Set.of());
    }

    public static void clear() {
        TenantContext.clear();
    }
}
