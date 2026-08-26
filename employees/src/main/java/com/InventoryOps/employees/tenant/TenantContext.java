package com.InventoryOps.employees.tenant;

import java.util.Set;
import java.util.UUID;

/**
 * Per-request tenant/identity context (architecture doc Section 4).
 *
 * <p>Populated exclusively by {@link TenantFilter} from gateway-injected trusted headers. Money
 * moves through this service, so the rule is absolute: {@code organization_id} is NEVER read from a
 * request body or query string — only from the gateway-injected header/claim.
 */
public final class TenantContext {

    private static final ThreadLocal<TenantContext> CURRENT = new ThreadLocal<>();

    private final UUID organizationId;
    private final UUID userId;
    private final Set<String> permissions;
    private final String requestId;
    private final String correlationId;

    private TenantContext(UUID organizationId, UUID userId, Set<String> permissions,
                          String requestId, String correlationId) {
        this.organizationId = organizationId;
        this.userId = userId;
        this.permissions = permissions == null ? Set.of() : Set.copyOf(permissions);
        this.requestId = requestId;
        this.correlationId = correlationId;
    }

    public static TenantContext of(UUID organizationId, UUID userId, Set<String> permissions,
                                   String requestId, String correlationId) {
        return new TenantContext(organizationId, userId, permissions, requestId, correlationId);
    }

    static void set(TenantContext context) {
        CURRENT.set(context);
    }

    static void clear() {
        CURRENT.remove();
    }

    private static TenantContext current() {
        TenantContext ctx = CURRENT.get();
        if (ctx == null) {
            throw new IllegalStateException("No TenantContext bound to this thread. Every code path "
                    + "touching payment data must run inside a request processed by TenantFilter.");
        }
        return ctx;
    }

    public static UUID getOrganizationId() {
        return current().organizationId;
    }

    public static UUID getOrganizationIdOrNull() {
        TenantContext ctx = CURRENT.get();
        return ctx == null ? null : ctx.organizationId;
    }

    public static UUID getUserId() {
        return current().userId;
    }

    public static boolean hasPermission(String permission) {
        return current().permissions.contains(permission);
    }

    public static String getRequestId() {
        TenantContext ctx = CURRENT.get();
        return ctx == null ? null : ctx.requestId;
    }

    public static String getCorrelationId() {
        TenantContext ctx = CURRENT.get();
        return ctx == null ? null : ctx.correlationId;
    }
}
