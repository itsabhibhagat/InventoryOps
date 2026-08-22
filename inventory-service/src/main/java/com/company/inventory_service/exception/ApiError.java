package com.company.inventory_service.exception;

/** Matches the common error shape in the architecture doc, Section 33. */
public record ApiError(ErrorBody error) {

    public record ErrorBody(String code, String message, String requestId) {
    }

    public static ApiError of(String code, String message, String requestId) {
        return new ApiError(new ErrorBody(code, message, requestId));
    }
}
