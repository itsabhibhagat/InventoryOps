package com.InventoryOps.payroll.controller;

import com.InventoryOps.payroll.dto.EmployeeLaborRateResponse;
import com.InventoryOps.payroll.service.SalaryStructureService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/**
 * Read-only, service-to-service endpoint for inventory-service's cost tracking (architecture doc
 * Section 20). Deliberately separate from {@link SalaryStructureController} (public
 * salary-structure CRUD) — this is the one narrow slice of salary data another service is allowed
 * to read, not general access to SalaryStructure.
 */
@RestController
@RequestMapping("/internal/v1/employees")
@RequiredArgsConstructor
public class InternalEmployeeRateController {

    private final SalaryStructureService salaryStructureService;

    @GetMapping("/{employeeId}/labor-rate")
    public ResponseEntity<EmployeeLaborRateResponse> getLaborRate(@PathVariable String employeeId) {
        EmployeeLaborRateResponse response = salaryStructureService.getCurrentLaborRate(employeeId);
        return response == null ? ResponseEntity.notFound().build() : ResponseEntity.ok(response);
    }
}
