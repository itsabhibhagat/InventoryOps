package com.InventoryOps.authservice.service;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The fixed set of business services an org can be enabled/disabled for (architecture doc Section
 * 3/5). The map keys here are what every business service's own {@code app.service-name} config
 * uses (e.g. inventory-service's is literally {@code INVENTORY}) — they MUST match exactly, since
 * that's the map key inventory-service's own {@code ServiceStatusGuard} looks up. The values are
 * only for the user-facing {@code GET /api/v1/me/services} friendly shape (Section 7).
 */
public final class ServiceCatalog {

    public static final Map<String, String> INTERNAL_TO_FRIENDLY = new LinkedHashMap<>();

    static {
        INTERNAL_TO_FRIENDLY.put("INVENTORY", "inventory");
        INTERNAL_TO_FRIENDLY.put("EMPLOYEE", "employeeManagement");
        INTERNAL_TO_FRIENDLY.put("PAYROLL", "payroll");
        INTERNAL_TO_FRIENDLY.put("PAYMENT", "payment");
        INTERNAL_TO_FRIENDLY.put("AUDIT", "audit");
    }

    private ServiceCatalog() {
    }

    public static boolean isValid(String internalName) {
        return INTERNAL_TO_FRIENDLY.containsKey(internalName);
    }
}
