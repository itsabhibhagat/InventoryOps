package com.company.inventory_service.web;

import com.company.inventory_service.dto.ActivityDtos.CostResponse;
import com.company.inventory_service.dto.ActivityDtos.CreateRequest;
import com.company.inventory_service.dto.ActivityDtos.LaborRequest;
import com.company.inventory_service.dto.ActivityDtos.Response;
import com.company.inventory_service.security.RequirePermission;
import com.company.inventory_service.service.ActivityService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

/** Job/Recipe/BOM anchor — kept as a lightweight sub-module inside Inventory Service (Section 11). */
@RestController
@RequestMapping("/api/v1/inventory/activities")
public class ActivityController {

    private final ActivityService service;

    public ActivityController(ActivityService service) {
        this.service = service;
    }

    @PostMapping
    @RequirePermission("inventory.create")
    public ResponseEntity<Response> create(@Valid @RequestBody CreateRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(Response.from(service.create(request)));
    }

    @GetMapping("/{id}")
    @RequirePermission("inventory.view")
    public Response get(@PathVariable UUID id) {
        return Response.from(service.get(id));
    }

    @PostMapping("/{id}/labor")
    @RequirePermission("inventory.stock_out")
    public ResponseEntity<Void> addLabor(@PathVariable UUID id, @Valid @RequestBody LaborRequest request) {
        service.addLabor(id, request);
        return ResponseEntity.status(HttpStatus.CREATED).build();
    }

    @GetMapping("/{id}/cost")
    @RequirePermission("inventory.report")
    public CostResponse cost(@PathVariable UUID id) {
        return service.cost(id);
    }
}
