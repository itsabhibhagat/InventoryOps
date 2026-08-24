package com.InventoryOps.authservice.controller;

import com.InventoryOps.authservice.dto.ServiceConfigResponse;
import com.InventoryOps.authservice.exception.Exceptions;
import com.InventoryOps.authservice.service.OrgServiceConfigService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/**
 * Service-to-service only (architecture doc Section 5/8/24) — never exposed through a public
 * gateway route table. Authenticates via a shared internal-service-token bearer, the same
 * convention every other {@code /internal/v1/*} endpoint in this repo already uses (e.g.
 * inventory-service's own internal clients) — not a user JWT, so it's exempt from {@link
 * com.InventoryOps.authservice.security.AuthenticationFilter}.
 */
@RestController
@RequestMapping("/internal/v1/organizations")
public class InternalOrganizationController {

    private final OrgServiceConfigService orgServiceConfigService;
    private final String internalServiceToken;

    public InternalOrganizationController(OrgServiceConfigService orgServiceConfigService,
                                           @Value("${app.internal-service-token}") String internalServiceToken) {
        this.orgServiceConfigService = orgServiceConfigService;
        this.internalServiceToken = internalServiceToken;
    }

    @GetMapping("/{orgId}/service-config")
    public ServiceConfigResponse getServiceConfig(@PathVariable UUID orgId,
                                                   @RequestHeader("Authorization") String authorization) {
        String expected = "Bearer " + internalServiceToken;
        if (!expected.equals(authorization)) {
            throw Exceptions.unauthorized("Invalid internal service credential");
        }
        return orgServiceConfigService.getInternalConfig(orgId);
    }
}
