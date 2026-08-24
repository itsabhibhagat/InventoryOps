package com.InventoryOps.apigateway.exception;

/**
 * Same {@code {"error":{"code","message","requestId"}}} shape every other service in this repo
 * uses (architecture doc Section 33) — kept identical here so a client can't tell, from the error
 * body alone, whether a request failed at the gateway or behind it.
 */
public record ApiError(Error error) {

    public record Error(String code, String message, String requestId) {
    }

    public static ApiError of(String code, String message, String requestId) {
        return new ApiError(new Error(code, message, requestId));
    }
}
