package com.InventoryOps.authservice.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class AuthDtos {
    private AuthDtos() {
    }

    public record SignupRequest(
            @NotBlank String organizationName,
            @NotBlank @Email String ownerEmail,
            @NotBlank @Size(min = 8) String ownerPassword) {
    }

    public record SignupResponse(UUID organizationId, UUID userId, String email) {
    }

    public record LoginRequest(@NotBlank @Email String email, @NotBlank String password) {
    }

    public record RefreshRequest(@NotBlank String refreshToken) {
    }

    public record LogoutRequest(@NotBlank String refreshToken) {
    }

    public record TokenResponse(String accessToken, String refreshToken) {
    }

    public record MeResponse(UUID userId, UUID organizationId, String email, List<String> roles) {
    }

    /** Architecture doc Section 7 — friendly camelCase keys, boolean values. */
    public record ServicesResponse(UUID organizationId, Map<String, Boolean> services, int version) {
    }

    public record PermissionsResponse(List<String> permissions) {
    }

    /**
     * Single-hop identity resolution for the API Gateway (architecture doc Section 10): userId,
     * organizationId and permissions in one response instead of two ({@code GET /me} +
     * {@code GET /me/permissions}), since the Gateway calls this on every proxied request to a
     * downstream business service. Same {@link com.InventoryOps.authservice.security.CurrentUserContext}
     * data those two endpoints already expose — no new resolution logic.
     */
    public record GatewayContextResponse(UUID userId, UUID organizationId, List<String> roles, List<String> permissions) {
    }
}
