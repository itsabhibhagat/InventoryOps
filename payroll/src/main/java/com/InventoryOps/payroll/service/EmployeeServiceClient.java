package com.InventoryOps.payroll.service;

import java.util.Map;

public interface EmployeeServiceClient {
    Map<String, Object> getEmployeeInternal(String employeeId);
}
