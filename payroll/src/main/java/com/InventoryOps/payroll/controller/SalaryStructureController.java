package com.InventoryOps.payroll.controller;

import com.InventoryOps.payroll.dto.SalaryStructureCreateRequest;
import com.InventoryOps.payroll.dto.SalaryStructureResponse;
import com.InventoryOps.payroll.service.SalaryStructureService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/salary-structures")
@RequiredArgsConstructor
@Tag(name = "Salary Structure Management", description = "Operations for configuring and managing employee salary components, allowances, and deductions")
public class SalaryStructureController {

    private final SalaryStructureService salaryStructureService;

    @PostMapping
    @Operation(summary = "Create salary structure", description = "Creates a new salary structure with basic salary and dynamic components for an employee.")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Salary structure created"),
            @ApiResponse(responseCode = "404", description = "Employee not found in local ref")
    })
    public ResponseEntity<SalaryStructureResponse> createStructure(
            @Valid @RequestBody SalaryStructureCreateRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(salaryStructureService.createStructure(request));
    }

    @GetMapping("/employee/{employeeId}")
    @Operation(summary = "Get active salary structure", description = "Retrieves the current active salary structure and components for an employee.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Active structure found"),
            @ApiResponse(responseCode = "404", description = "No active salary structure found")
    })
    public ResponseEntity<SalaryStructureResponse> getActiveStructure(
            @Parameter(description = "Employee ID, e.g. EMP-1001") @PathVariable String employeeId) {
        return ResponseEntity.ok(salaryStructureService.getActiveStructure(employeeId));
    }

    @PutMapping("/{id}")
    @Operation(summary = "Update salary structure", description = "Updates basic salary and component values for a salary structure.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Structure updated"),
            @ApiResponse(responseCode = "404", description = "Salary structure not found")
    })
    public ResponseEntity<SalaryStructureResponse> updateStructure(
            @Parameter(description = "Salary structure ID") @PathVariable Long id,
            @Valid @RequestBody SalaryStructureCreateRequest request) {
        return ResponseEntity.ok(salaryStructureService.updateStructure(id, request));
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "Deactivate salary structure", description = "Deactivates a salary structure.")
    @ApiResponses({
            @ApiResponse(responseCode = "204", description = "Structure deactivated"),
            @ApiResponse(responseCode = "404", description = "Salary structure not found")
    })
    public ResponseEntity<Void> deactivateStructure(
            @Parameter(description = "Salary structure ID") @PathVariable Long id) {
        salaryStructureService.deactivateStructure(id);
        return ResponseEntity.noContent().build();
    }
}
