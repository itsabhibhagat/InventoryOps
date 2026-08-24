package com.InventoryOps.authservice.controller;

import com.InventoryOps.authservice.dto.AuthDtos.GatewayContextResponse;
import com.InventoryOps.authservice.dto.AuthDtos.MeResponse;
import com.InventoryOps.authservice.dto.AuthDtos.PermissionsResponse;
import com.InventoryOps.authservice.dto.AuthDtos.ServicesResponse;
import com.InventoryOps.authservice.security.CurrentUserContext;
import com.InventoryOps.authservice.service.OrgServiceConfigService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.ArrayList;

/**
 * Architecture doc Section 7/33 — all require a valid access token (enforced by
 * AuthenticationFilter). Reads entirely from {@link CurrentUserContext}, not the DB again —
 * AuthenticationFilter already resolved roles/permissions inside a transaction (see {@link
 * com.InventoryOps.authservice.security.PrincipalResolver}); re-querying here would either repeat
 * that work or reintroduce the same detached-lazy-collection risk it was built to avoid.
 */
@RestController
@RequestMapping("/api/v1/me")
@RequiredArgsConstructor
public class MeController {

    private final OrgServiceConfigService orgServiceConfigService;

    @GetMapping
    public MeResponse getMe() {
        var current = CurrentUserContext.get();
        return new MeResponse(current.userId(), current.organizationId(), current.email(),
                new ArrayList<>(current.roles()));
    }

    @GetMapping("/services")
    public ServicesResponse getServices() {
        return orgServiceConfigService.getFriendlyConfig(CurrentUserContext.get().organizationId());
    }

    @GetMapping("/permissions")
    public PermissionsResponse getPermissions() {
        return new PermissionsResponse(new ArrayList<>(CurrentUserContext.get().permissions()));
    }

    /**
     * Called by the API Gateway (not end users) on every proxied request to a downstream business
     * service, using the caller's own forwarded {@code Authorization} bearer token — same
     * authentication path as every other {@code /me/**} route, just returning the combined
     * userId/organizationId/roles/permissions the Gateway needs to inject as
     * {@code X-User-Id}/{@code X-Org-Id}/{@code X-Permissions} headers, in one round trip instead
     * of two. See api-gateway's {@code AuthContextGatewayFilterFactory}.
     */
    @GetMapping("/context")
    public GatewayContextResponse getContext() {
        var current = CurrentUserContext.get();
        return new GatewayContextResponse(current.userId(), current.organizationId(),
                new ArrayList<>(current.roles()), new ArrayList<>(current.permissions()));
    }
}
