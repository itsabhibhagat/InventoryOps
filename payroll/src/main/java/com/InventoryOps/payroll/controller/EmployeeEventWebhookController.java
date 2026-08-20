package com.InventoryOps.payroll.controller;

import com.InventoryOps.payroll.dto.DeactivationEventPayload;
import com.InventoryOps.payroll.dto.EmployeeEventPayload;
import com.InventoryOps.payroll.service.EmployeeRefSyncService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/internal/v1/events")
@RequiredArgsConstructor
@Slf4j
public class EmployeeEventWebhookController {

    private final EmployeeRefSyncService employeeRefSyncService;

    @PostMapping("/employee-created")
    public ResponseEntity<Void> handleEmployeeCreated(@RequestBody EmployeeEventPayload payload) {
        log.info("Received employee-created webhook for: {}", payload.employeeId());
        employeeRefSyncService.handleEmployeeCreated(payload);
        return ResponseEntity.ok().build();
    }

    @PostMapping("/employee-updated")
    public ResponseEntity<Void> handleEmployeeUpdated(@RequestBody EmployeeEventPayload payload) {
        log.info("Received employee-updated webhook for: {}", payload.employeeId());
        employeeRefSyncService.handleEmployeeUpdated(payload);
        return ResponseEntity.ok().build();
    }

    @PostMapping("/employee-deactivated")
    public ResponseEntity<Void> handleEmployeeDeactivated(@RequestBody DeactivationEventPayload payload) {
        log.info("Received employee-deactivated webhook for: {}", payload.employeeId());
        employeeRefSyncService.handleEmployeeDeactivated(payload);
        return ResponseEntity.ok().build();
    }
}
