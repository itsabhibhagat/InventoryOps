package com.InventoryOps.payment.exception;

/** 401 UNAUTHORIZED — missing/invalid credential (user JWT context or, here, a service credential). */
public class UnauthorizedException extends RuntimeException {
    public UnauthorizedException(String message) {
        super(message);
    }
}
