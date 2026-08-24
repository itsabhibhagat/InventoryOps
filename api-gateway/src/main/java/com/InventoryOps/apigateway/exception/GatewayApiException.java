package com.InventoryOps.apigateway.exception;

import org.springframework.http.HttpStatus;

/** Carries the HTTP status + {@link ApiError} code/message a WebFlux error handler renders. */
public class GatewayApiException extends RuntimeException {

    private final HttpStatus status;
    private final String code;

    public GatewayApiException(HttpStatus status, String code, String message) {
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
