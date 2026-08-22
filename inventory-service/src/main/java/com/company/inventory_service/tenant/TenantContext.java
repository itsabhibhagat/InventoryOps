package com.company.inventory_service.tenant;

import java.util.Collections;
import java.util.Set;
import java.util.UUID;

/**
 * Per-request tenant/identity context.
 *
 * <p>Populated exclusively by {@link TenantFilter} from gateway-injected,
 * trusted headers (architecture doc Section 4: "Every downstream service
 * reads organization_id ONLY from the gateway-injected header/claim, never
 * from the request body/query string"). Never trust any other source.
 */
public final class TenantContext {

    private static final ThreadLocal<TenantContext> CURRENT = new ThreadLocal<>();

    private final UUID organizationId;
    private final UUID userId;
    private final Set<String> permissions;
    private final Set<UUID> locationScope;
    private final String requestId;
    private final String correlationId;

    private TenantContext(UUID organizationId, UUID userId, Set<String> permissions,
                           Set<UUID> locationScope, String requestId, String correlationId) {
        this.organizationId = organizationId;
        this.userId = userId;
        this.permissions = permissions == null ? Set.of() : Set.copyOf(permissions);
        this.locationScope = locationScope == null ? Set.of() : Set.copyOf(locationScope);
        this.requestId = requestId;
        this.correlationId = correlationId;
    }

    public static TenantContext of(UUID organizationId, UUID userId, Set<String> permissions,
                                    Set<UUID> locationScope, String requestId, String correlationId) {
        return new TenantContext(organizationId, userId, permissions, locationScope, requestId, correlationId);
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
            throw new IllegalStateException(
                    "No TenantContext bound to this thread. Every code path touching tenant data must run "
                            + "within a request processed by TenantFilter (or explicitly propagate context to worker threads).");
        }
        return ctx;
    }

    public static UUID getOrganizationId() {
        return current().organizationId;
    }

    /** Returns the bound organization id, or {@code null} if no context is bound (e.g. background threads). */
    public static UUID getOrganizationIdOrNull() {
        TenantContext ctx = CURRENT.get();
        return ctx == null ? null : ctx.organizationId;
    }

    public static UUID getUserId() {
        return current().userId;
    }

    public static Set<String> getPermissions() {
        return current().permissions;
    }

    public static boolean hasPermission(String permission) {
        return current().permissions.contains(permission);
    }

    /** Empty set means "no location restriction" (e.g. Company Admin / Owner). */
    public static Set<UUID> getLocationScope() {
        return current().locationScope;
    }

    public static boolean isLocationInScope(UUID locationId) {
        Set<UUID> scope = current().locationScope;
        return scope.isEmpty() || scope.contains(locationId);
    }

    public static String getRequestId() {
        TenantContext ctx = CURRENT.get();
        return ctx == null ? null : ctx.requestId;
    }

    public static String getCorrelationId() {
        TenantContext ctx = CURRENT.get();
        return ctx == null ? null : ctx.correlationId;
    }

    public static Set<UUID> emptyScope() {
        return Collections.emptySet();
    }
}
