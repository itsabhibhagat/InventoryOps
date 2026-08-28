package com.InventoryOps.auditservice.security;

import com.InventoryOps.auditservice.exception.ForbiddenPermissionException;
import com.InventoryOps.auditservice.tenant.TenantContext;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.reflect.MethodSignature;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.lang.reflect.Method;

/**
 * No service-status check here, unlike every other business service's equivalent aspect — AUDIT is
 * "always on" (Section 33's API table: "AUDIT always on"), matching Auth's own always-on model
 * (Section 3: both are platform services, not toggleable per org).
 */
@Aspect
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 100)
public class PermissionAspect {

    private final boolean permissionsEnforced;

    public PermissionAspect(@Value("${app.security.enforce-permissions:true}") boolean permissionsEnforced) {
        this.permissionsEnforced = permissionsEnforced;
    }

    @Around("@annotation(com.InventoryOps.auditservice.security.RequirePermission) "
            + "|| @within(com.InventoryOps.auditservice.security.RequirePermission)")
    public Object enforce(ProceedingJoinPoint joinPoint) throws Throwable {
        Method method = ((MethodSignature) joinPoint.getSignature()).getMethod();
        RequirePermission annotation = method.getAnnotation(RequirePermission.class);
        if (annotation == null) {
            annotation = joinPoint.getTarget().getClass().getAnnotation(RequirePermission.class);
        }

        if (permissionsEnforced && annotation != null && !TenantContext.hasPermission(annotation.value())) {
            throw new ForbiddenPermissionException(annotation.value());
        }
        return joinPoint.proceed();
    }
}
