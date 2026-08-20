package com.InventoryOps.employees.controller;

import com.InventoryOps.employees.dto.EmployeeInternalResponse;
import com.InventoryOps.employees.service.EmployeeService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/internal/v1/employees")
@RequiredArgsConstructor
public class InternalEmployeeController {

    private final EmployeeService employeeService;

    @GetMapping("/{employeeId}")
    public ResponseEntity<EmployeeInternalResponse> getEmployeeInternal(@PathVariable String employeeId) {
        return ResponseEntity.ok(employeeService.getEmployeeInternal(employeeId));
    }
}
