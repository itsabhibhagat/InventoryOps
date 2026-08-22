package com.company.inventory_service.security;

import com.company.inventory_service.exception.Exceptions;
import com.company.inventory_service.tenant.TenantContext;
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

    public PermissionAspect(ServiceStatusGuard serviceStatusGuard,
                             @Value("${app.service-name}") String serviceName) {
        this.serviceStatusGuard = serviceStatusGuard;
        this.serviceName = serviceName;
    }

    @Around("@annotation(com.company.inventory_service.security.RequirePermission) "
            + "|| @within(com.company.inventory_service.security.RequirePermission)")
    public Object enforce(ProceedingJoinPoint joinPoint) throws Throwable {
        Method method = ((MethodSignature) joinPoint.getSignature()).getMethod();
        RequirePermission annotation = method.getAnnotation(RequirePermission.class);
        if (annotation == null) {
            annotation = joinPoint.getTarget().getClass().getAnnotation(RequirePermission.class);
        }

        // Section 9: service-status check always runs BEFORE the permission check.
        serviceStatusGuard.ensureEnabled(TenantContext.getOrganizationId(), serviceName);

        if (annotation != null && !TenantContext.hasPermission(annotation.value())) {
            throw Exceptions.forbiddenPermission(annotation.value());
        }

        return joinPoint.proceed();
    }
}
