package com.company.inventory_service.web;

import com.company.inventory_service.dto.WastageDtos.CreateRequest;
import com.company.inventory_service.dto.WastageDtos.Response;
import com.company.inventory_service.idempotency.IdempotencyService;
import com.company.inventory_service.security.RequirePermission;
import com.company.inventory_service.service.WastageService;
import jakarta.validation.Valid;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/inventory/wastage")
public class WastageController {

    private final WastageService service;
    private final IdempotencyService idempotencyService;

    public WastageController(WastageService service, IdempotencyService idempotencyService) {
        this.service = service;
        this.idempotencyService = idempotencyService;
    }

    @PostMapping
    @RequirePermission("inventory.stock_out")
    public ResponseEntity<Response> record(@Valid @RequestBody CreateRequest request,
                                            @RequestHeader("Idempotency-Key") String idempotencyKey) {
        var result = idempotencyService.execute("wastage", idempotencyKey, request, Response.class,
                () -> Response.from(service.record(request)));
        return ResponseEntity.status(HttpStatus.CREATED).body(result.body());
    }

    @GetMapping
    @RequirePermission("inventory.view")
    public Page<Response> list(Pageable pageable) {
        return service.list(pageable).map(Response::from);
    }
}
