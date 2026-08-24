package com.InventoryOps.authservice.controller;

import com.InventoryOps.authservice.enums.ServiceStatus;
import com.InventoryOps.authservice.exception.Exceptions;
import com.InventoryOps.authservice.security.CurrentUserContext;
import com.InventoryOps.authservice.service.OrgServiceConfigService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Architecture doc Section 6/33 — Owner/Company Admin only ({@code org.admin.manage_services}).
 * {@code {service}} is one of INVENTORY|EMPLOYEE|PAYROLL|PAYMENT|AUDIT (case-insensitive on input,
 * stored upper-case — see {@link com.InventoryOps.authservice.service.ServiceCatalog}).
 */
@RestController
@RequestMapping("/api/v1/admin/services")
@RequiredArgsConstructor
public class AdminController {

    private static final String MANAGE_SERVICES_PERMISSION = "org.admin.manage_services";

    private final OrgServiceConfigService orgServiceConfigService;

    @PostMapping("/{service}/enable")
    public ResponseEntity<Void> enable(@PathVariable String service) {
        requirePermission();
        var current = CurrentUserContext.get();
        orgServiceConfigService.setStatus(current.organizationId(), service.toUpperCase(), ServiceStatus.ENABLED, current.userId());
        return ResponseEntity.ok().build();
    }

    @PostMapping("/{service}/disable")
    public ResponseEntity<Void> disable(@PathVariable String service) {
        requirePermission();
        var current = CurrentUserContext.get();
        orgServiceConfigService.setStatus(current.organizationId(), service.toUpperCase(), ServiceStatus.DISABLED, current.userId());
        return ResponseEntity.ok().build();
    }

    private void requirePermission() {
        if (!CurrentUserContext.get().hasPermission(MANAGE_SERVICES_PERMISSION)) {
            throw Exceptions.forbiddenPermission(MANAGE_SERVICES_PERMISSION);
        }
    }
}
