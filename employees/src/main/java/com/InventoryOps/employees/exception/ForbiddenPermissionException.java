package com.InventoryOps.employees.exception;

/** 403 FORBIDDEN — caller lacks the required permission (Section 9). */
public class ForbiddenPermissionException extends RuntimeException {
    public ForbiddenPermissionException(String permission) {
        super("Missing required permission: " + permission);
    }
}
