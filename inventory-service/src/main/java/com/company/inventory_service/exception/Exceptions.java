package com.company.inventory_service.exception;

import org.springframework.http.HttpStatus;

/**
 * Factory methods for the standard error codes defined in the architecture doc, Section 33:
 * UNAUTHORIZED(401), FORBIDDEN_PERMISSION(403), SERVICE_DISABLED(403), TENANT_MISMATCH(404),
 * VALIDATION_ERROR(422), CONFLICT(409), IDEMPOTENCY_KEY_REUSED_WITH_DIFFERENT_PAYLOAD(409).
 */
public final class Exceptions {

    private Exceptions() {
    }

    public static ApiException unauthorized(String message) {
        return new ApiException(HttpStatus.UNAUTHORIZED, "UNAUTHORIZED", message);
    }

    public static ApiException forbiddenPermission(String permission) {
        return new ApiException(HttpStatus.FORBIDDEN, "FORBIDDEN_PERMISSION",
                "Missing required permission: " + permission);
    }

    public static ApiException forbiddenLocationScope(String message) {
        return new ApiException(HttpStatus.FORBIDDEN, "FORBIDDEN_PERMISSION", message);
    }

    public static ApiException serviceDisabled(String serviceName) {
        return new ApiException(HttpStatus.FORBIDDEN, "SERVICE_DISABLED",
                serviceName + " is not enabled for this organization");
    }

    /** Deliberately 404, not 403, so a cross-tenant probe cannot confirm the resource even exists (Section 35). */
    public static ApiException notFoundOrTenantMismatch(String resourceType, Object id) {
        return new ApiException(HttpStatus.NOT_FOUND, "TENANT_MISMATCH",
                resourceType + " " + id + " not found");
    }

    public static ApiException validation(String message) {
        return new ApiException(HttpStatus.valueOf(422), "VALIDATION_ERROR", message);
    }

    public static ApiException conflict(String code, String message) {
        return new ApiException(HttpStatus.CONFLICT, code, message);
    }

    public static ApiException insufficientStock(String productId, String locationId) {
        return new ApiException(HttpStatus.CONFLICT, "INSUFFICIENT_STOCK",
                "Insufficient stock for product " + productId + " at location " + locationId);
    }

    public static ApiException idempotencyKeyReused() {
        return new ApiException(HttpStatus.CONFLICT, "IDEMPOTENCY_KEY_REUSED_WITH_DIFFERENT_PAYLOAD",
                "Idempotency-Key was already used with a different request payload");
    }
}
