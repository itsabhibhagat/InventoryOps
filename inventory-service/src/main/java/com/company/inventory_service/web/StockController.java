package com.company.inventory_service.web;

import com.company.inventory_service.dto.StockDtos.ReorderLevelRequest;
import com.company.inventory_service.dto.StockDtos.Response;
import com.company.inventory_service.security.RequirePermission;
import com.company.inventory_service.service.StockService;
import com.company.inventory_service.tenant.TenantContext;
import jakarta.validation.Valid;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/inventory/stock")
public class StockController {

    private final StockService service;

    public StockController(StockService service) {
        this.service = service;
    }

    @GetMapping
    @RequirePermission("inventory.view")
    public Page<Response> list(Pageable pageable) {
        return service.list(TenantContext.getOrganizationId(), pageable).map(Response::from);
    }

    /** Section 2B/21's "stock < reorder_level" exception rule — this is what feeds it non-zero thresholds. */
    @GetMapping("/below-reorder-level")
    @RequirePermission("inventory.view")
    public List<Response> belowReorderLevel() {
        return service.belowReorderLevel(TenantContext.getOrganizationId()).stream().map(Response::from).toList();
    }

    @PatchMapping("/{productId}/{locationId}/reorder-level")
    @RequirePermission("inventory.update")
    public Response setReorderLevel(@PathVariable UUID productId, @PathVariable UUID locationId,
                                     @Valid @RequestBody ReorderLevelRequest request) {
        return Response.from(service.setReorderLevel(productId, locationId, request.reorderLevel()));
    }
}
