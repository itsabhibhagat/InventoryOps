package com.InventoryOps.employees.tenant;

import java.util.Set;
import java.util.UUID;

/**
 * Binds a {@link TenantContext} in tests.
 *
 * <p>Lives in the {@code tenant} package because {@code TenantContext.set} is package-private on
 * purpose: production code must never bind a tenant itself, only {@link TenantFilter} may. Tests
 * are the one legitimate exception, and putting the door here keeps it visible.
 */
public final class TenantTestSupport {

    public static final UUID TEST_ORG_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
    public static final UUID TEST_USER_ID = UUID.fromString("00000000-0000-0000-0000-0000000000ff");

    private TenantTestSupport() {
    }

    public static void bind() {
        bind(TEST_ORG_ID);
    }

    public static void bind(UUID organizationId) {
        TenantContext.set(TenantContext.of(organizationId, TEST_USER_ID,
                Set.of("employee.view", "employee.create", "employee.update", "employee.disable"),
                "test-request", "test-correlation"));
    }

    public static void clear() {
        TenantContext.clear();
    }
}
