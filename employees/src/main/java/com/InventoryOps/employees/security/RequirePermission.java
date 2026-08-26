package com.InventoryOps.employees.security;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Declares the permission code (e.g. "payment.create") required to invoke a method (Section 9).
 * {@link PermissionAspect} enforces service-status first, then the permission — in that order,
 * exactly as the doc mandates.
 */
@Target({ElementType.METHOD, ElementType.TYPE})
@Retention(RetentionPolicy.RUNTIME)
public @interface RequirePermission {
    String value();
}
