package com.InventoryOps.payroll.dto;

import java.math.BigDecimal;

/**
 * Internal, read-only response for inventory-service's cost-tracking labor-rate lookup
 * (architecture doc Section 20). {@code hourlyRate} is derived from the employee's active
 * {@code SalaryStructure.basicSalary} — see {@link com.InventoryOps.payroll.service.SalaryStructureService#getCurrentLaborRate}
 * for the monthly-to-hourly conversion policy.
 */
public record EmployeeLaborRateResponse(String employeeId, String name, BigDecimal hourlyRate) {
}
