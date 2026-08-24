package com.InventoryOps.authservice.exception;

import org.springframework.http.HttpStatus;

/** Factory methods for the standard error codes defined in the architecture doc, Section 33. */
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

    public static ApiException validation(String message) {
        return new ApiException(HttpStatus.valueOf(422), "VALIDATION_ERROR", message);
    }

    public static ApiException conflict(String code, String message) {
        return new ApiException(HttpStatus.CONFLICT, code, message);
    }

    public static ApiException notFound(String code, String message) {
        return new ApiException(HttpStatus.NOT_FOUND, code, message);
    }
}
