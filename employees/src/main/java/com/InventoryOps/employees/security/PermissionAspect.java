package com.InventoryOps.employees.security;

import com.InventoryOps.employees.exception.ForbiddenPermissionException;
import com.InventoryOps.employees.tenant.TenantContext;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.reflect.MethodSignature;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.lang.reflect.Method;

@Aspect
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 100)
public class PermissionAspect {

    private final ServiceStatusGuard serviceStatusGuard;
    private final String serviceName;
    private final boolean permissionsEnforced;

    public PermissionAspect(ServiceStatusGuard serviceStatusGuard,
                            @Value("${app.service-name:EMPLOYEE}") String serviceName,
                            @Value("${app.security.enforce-permissions:true}") boolean permissionsEnforced) {
        this.serviceStatusGuard = serviceStatusGuard;
        this.serviceName = serviceName;
        this.permissionsEnforced = permissionsEnforced;
    }

    @Around("@annotation(com.InventoryOps.employees.security.RequirePermission) "
            + "|| @within(com.InventoryOps.employees.security.RequirePermission)")
    public Object enforce(ProceedingJoinPoint joinPoint) throws Throwable {
        Method method = ((MethodSignature) joinPoint.getSignature()).getMethod();
        RequirePermission annotation = method.getAnnotation(RequirePermission.class);
        if (annotation == null) {
            annotation = joinPoint.getTarget().getClass().getAnnotation(RequirePermission.class);
        }

        // Section 9: service-status check always runs BEFORE the permission check.
        serviceStatusGuard.ensureEnabled(TenantContext.getOrganizationId(), serviceName);

        if (permissionsEnforced && annotation != null && !TenantContext.hasPermission(annotation.value())) {
            throw new ForbiddenPermissionException(annotation.value());
        }
        return joinPoint.proceed();
    }
}
