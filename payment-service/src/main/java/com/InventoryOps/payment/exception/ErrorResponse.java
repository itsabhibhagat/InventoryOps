package com.InventoryOps.payment.exception;

/**
 * The common error shape every service in this repo uses (architecture doc Section 33):
 * {@code {"error":{"code","message","requestId"}}}. Previously this record was
 * {@code {timestamp,status,error,message,path}} — a different shape from every other service,
 * including no {@code requestId} at all, which is part of the documented contract.
 */
public record ErrorResponse(Error error) {

    public record Error(String code, String message, String requestId) {
    }

    public static ErrorResponse of(String code, String message, String requestId) {
        return new ErrorResponse(new Error(code, message, requestId));
    }
}
