package com.company.inventory_service.web;

import com.company.inventory_service.dto.SupplierDtos.CreateRequest;
import com.company.inventory_service.dto.SupplierDtos.Response;
import com.company.inventory_service.dto.SupplierDtos.UpdateRequest;
import com.company.inventory_service.security.RequirePermission;
import com.company.inventory_service.service.SupplierService;
import jakarta.validation.Valid;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/inventory/suppliers")
public class SupplierController {

    private final SupplierService service;

    public SupplierController(SupplierService service) {
        this.service = service;
    }

    @GetMapping
    @RequirePermission("inventory.view")
    public Page<Response> list(Pageable pageable) {
        return service.list(pageable).map(Response::from);
    }

    @GetMapping("/{id}")
    @RequirePermission("inventory.view")
    public Response get(@PathVariable UUID id) {
        return Response.from(service.get(id));
    }

    @PostMapping
    @RequirePermission("inventory.create")
    public ResponseEntity<Response> create(@Valid @RequestBody CreateRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(Response.from(service.create(request.name(), request.contactInfo())));
    }

    @PatchMapping("/{id}")
    @RequirePermission("inventory.update")
    public Response update(@PathVariable UUID id, @Valid @RequestBody UpdateRequest request) {
        return Response.from(service.update(id, request.name(), request.contactInfo(), request.isActive()));
    }
}
