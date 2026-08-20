package com.InventoryOps.employees.exception;

public class DuplicateAadharException extends RuntimeException {
    public DuplicateAadharException(String aadharNumber) {
        super("Employee with Aadhar number already exists: " + aadharNumber);
    }
}
