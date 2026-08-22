package com.company.inventory_service.web;

import com.company.inventory_service.dto.CategoryDtos.CreateRequest;
import com.company.inventory_service.dto.CategoryDtos.Response;
import com.company.inventory_service.dto.CategoryDtos.UpdateRequest;
import com.company.inventory_service.security.RequirePermission;
import com.company.inventory_service.service.CategoryService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/inventory/categories")
public class CategoryController {

    private final CategoryService service;

    public CategoryController(CategoryService service) {
        this.service = service;
    }

    @GetMapping
    @RequirePermission("inventory.view")
    public List<Response> list() {
        return service.list().stream().map(Response::from).toList();
    }

    @PostMapping
    @RequirePermission("inventory.create")
    public ResponseEntity<Response> create(@Valid @RequestBody CreateRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(Response.from(service.create(request.name())));
    }

    @PatchMapping("/{id}")
    @RequirePermission("inventory.update")
    public Response rename(@PathVariable UUID id, @Valid @RequestBody UpdateRequest request) {
        return Response.from(service.rename(id, request.name()));
    }
}
