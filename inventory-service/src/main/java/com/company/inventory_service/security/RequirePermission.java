package com.company.inventory_service.security;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Declares the permission code (e.g. "inventory.stock_out") required to invoke a controller/service
 * method, per architecture doc Section 9. {@link PermissionAspect} enforces, in order:
 * (1) INVENTORY service is enabled for the org, (2) the caller holds this permission — service-status
 * is checked before permission, exactly as the doc mandates (Section 9: "the service-status check
 * always runs before the permission check").
 */
@Target({ElementType.METHOD, ElementType.TYPE})
@Retention(RetentionPolicy.RUNTIME)
public @interface RequirePermission {
    String value();
}
