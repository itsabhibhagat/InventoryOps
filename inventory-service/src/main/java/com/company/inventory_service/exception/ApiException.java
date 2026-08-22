package com.company.inventory_service.exception;

import org.springframework.http.HttpStatus;

/** Base type for all handled API errors. Carries the error code used in the common error shape (arch doc Section 33). */
public class ApiException extends RuntimeException {

    private final HttpStatus status;
    private final String code;

    public ApiException(HttpStatus status, String code, String message) {
        super(message);
        this.status = status;
        this.code = code;
    }

    public HttpStatus getStatus() {
        return status;
    }

    public String getCode() {
        return code;
    }
}
