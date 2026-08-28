package com.InventoryOps.auditservice.exception;

/** The common error shape every service in this repo uses (architecture doc Section 33). */
public record ErrorResponse(Error error) {

    public record Error(String code, String message, String requestId) {
    }

    public static ErrorResponse of(String code, String message, String requestId) {
        return new ErrorResponse(new Error(code, message, requestId));
    }
}
