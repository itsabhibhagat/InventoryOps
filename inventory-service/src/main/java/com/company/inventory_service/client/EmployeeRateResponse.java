package com.company.inventory_service.client;

import java.math.BigDecimal;

/**
 * Wire shape read from Payroll's {@code GET /internal/v1/employees/{id}/labor-rate} for labor-rate
 * snapshotting (Section 20). {@code employeeId} is Payroll's own business code (e.g. "EMP-1001"),
 * a plain String — not this service's UUID employee identifiers (see {@link PayrollServiceClient}'s
 * javadoc on the known ID-space mismatch).
 */
public record EmployeeRateResponse(String employeeId, String name, BigDecimal hourlyRate) {
}
