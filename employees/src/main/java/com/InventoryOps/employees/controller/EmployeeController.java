package com.InventoryOps.employees.controller;

import com.InventoryOps.employees.dto.*;
import com.InventoryOps.employees.enums.Department;
import com.InventoryOps.employees.enums.EmploymentStatus;
import com.InventoryOps.employees.service.EmployeeService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/employees")
@RequiredArgsConstructor
@Tag(name = "Employee Management", description = "Operations for managing employee records, lifecycle, and organizational assignments")
public class EmployeeController {

    private final EmployeeService employeeService;

    @PostMapping
    @Operation(summary = "Create a new employee", description = "Registers a new employee with auto-generated EMP-XXXX ID and fires EmployeeCreatedEvent.")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Employee created successfully"),
            @ApiResponse(responseCode = "400", description = "Validation failed for request fields"),
            @ApiResponse(responseCode = "409", description = "Employee with given Aadhar number already exists")
    })
    public ResponseEntity<EmployeeResponse> createEmployee(@Valid @RequestBody EmployeeCreateRequest request) {
        EmployeeResponse response = employeeService.createEmployee(request);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @GetMapping
    @Operation(summary = "Get paginated employees", description = "Retrieves a paginated list of all employees.")
    @ApiResponse(responseCode = "200", description = "Page of employees retrieved")
    public ResponseEntity<Page<EmployeeResponse>> getAllEmployees(@PageableDefault(size = 20) Pageable pageable) {
        return ResponseEntity.ok(employeeService.getAllEmployees(pageable));
    }

    @GetMapping("/{employeeId}")
    @Operation(summary = "Get employee by business ID", description = "Retrieves complete employee profile using business identifier (e.g. EMP-1001).")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Employee found"),
            @ApiResponse(responseCode = "404", description = "Employee not found")
    })
    public ResponseEntity<EmployeeResponse> getEmployee(
            @Parameter(description = "Business Employee ID, e.g. EMP-1001") @PathVariable String employeeId) {
        return ResponseEntity.ok(employeeService.getEmployeeByEmployeeId(employeeId));
    }

    @GetMapping("/department/{department}")
    @Operation(summary = "Filter employees by department", description = "Returns all employees assigned to a specific department.")
    @ApiResponse(responseCode = "200", description = "List of filtered employees")
    public ResponseEntity<List<EmployeeResponse>> getByDepartment(@PathVariable Department department) {
        return ResponseEntity.ok(employeeService.getEmployeesByDepartment(department));
    }

    @GetMapping("/status/{status}")
    @Operation(summary = "Filter employees by employment status", description = "Returns employees matching the status (ACTIVE, ON_LEAVE, TERMINATED).")
    @ApiResponse(responseCode = "200", description = "List of filtered employees")
    public ResponseEntity<List<EmployeeResponse>> getByStatus(@PathVariable EmploymentStatus status) {
        return ResponseEntity.ok(employeeService.getEmployeesByStatus(status));
    }

    @PatchMapping("/{employeeId}")
    @Operation(summary = "Partially update employee details", description = "Updates non-null attributes of an existing employee and fires EmployeeUpdatedEvent.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Employee updated"),
            @ApiResponse(responseCode = "404", description = "Employee not found")
    })
    public ResponseEntity<EmployeeResponse> updateEmployee(
            @Parameter(description = "Business Employee ID") @PathVariable String employeeId,
            @Valid @RequestBody EmployeeUpdateRequest request) {
        return ResponseEntity.ok(employeeService.updateEmployee(employeeId, request));
    }

    @DeleteMapping("/{employeeId}")
    @Operation(summary = "Deactivate employee (Soft delete)", description = "Sets employee status to TERMINATED and fires EmployeeDeactivatedEvent to notify downstream microservices.")
    @ApiResponses({
            @ApiResponse(responseCode = "204", description = "Employee deactivated successfully"),
            @ApiResponse(responseCode = "404", description = "Employee not found")
    })
    public ResponseEntity<Void> deactivateEmployee(
            @Parameter(description = "Business Employee ID") @PathVariable String employeeId) {
        employeeService.deactivateEmployee(employeeId);
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping("/{employeeId}/hard")
    @Operation(summary = "Hard delete employee", description = "Permanently removes an employee and cascading documents from the database.")
    @ApiResponses({
            @ApiResponse(responseCode = "204", description = "Employee permanently deleted"),
            @ApiResponse(responseCode = "404", description = "Employee not found")
    })
    public ResponseEntity<Void> hardDeleteEmployee(
            @Parameter(description = "Business Employee ID") @PathVariable String employeeId) {
        employeeService.deleteEmployee(employeeId);
        return ResponseEntity.noContent().build();
    }
}
