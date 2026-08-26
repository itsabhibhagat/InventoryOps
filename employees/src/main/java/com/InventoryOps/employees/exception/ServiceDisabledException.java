package com.InventoryOps.employees.exception;

/** 403 SERVICE_DISABLED — architecture doc Section 6 step 4 / Section 9. */
public class ServiceDisabledException extends RuntimeException {
    private final String serviceName;

    public ServiceDisabledException(String serviceName) {
        super("Service " + serviceName + " is not enabled for this organization");
        this.serviceName = serviceName;
    }

    public String getServiceName() {
        return serviceName;
    }
}
