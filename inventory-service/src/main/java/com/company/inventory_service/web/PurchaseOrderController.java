package com.company.inventory_service.web;

import com.company.inventory_service.dto.PurchaseOrderDtos.CreateRequest;
import com.company.inventory_service.dto.PurchaseOrderDtos.DelayReasonRequest;
import com.company.inventory_service.dto.PurchaseOrderDtos.ReceiptRequest;
import com.company.inventory_service.dto.PurchaseOrderDtos.ReceiptResponse;
import com.company.inventory_service.dto.PurchaseOrderDtos.Response;
import com.company.inventory_service.security.RequirePermission;
import com.company.inventory_service.service.PurchaseOrderService;
import jakarta.validation.Valid;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/inventory/purchase-orders")
public class PurchaseOrderController {

    private final PurchaseOrderService service;

    public PurchaseOrderController(PurchaseOrderService service) {
        this.service = service;
    }

    @GetMapping
    @RequirePermission("inventory.view")
    public Page<Response> list(Pageable pageable) {
        return service.list(pageable).map(po -> Response.from(po, service.items(po.getId())));
    }

    /** The "PO delayed" exception rule (architecture doc Section 2B/21) — POs still awaiting
     * delivery whose expected date has passed. Declared before {@code /{id}} so "overdue" is never
     * accidentally parsed as a PO id (Spring MVC would route it correctly either way — literal
     * segments beat path variables — but the order reads clearer). */
    @GetMapping("/overdue")
    @RequirePermission("inventory.view")
    public List<Response> overdue() {
        return service.overdue().stream().map(po -> Response.from(po, service.items(po.getId()))).toList();
    }

    @GetMapping("/{id}")
    @RequirePermission("inventory.view")
    public Response get(@PathVariable UUID id) {
        return Response.from(service.get(id), service.items(id));
    }

    @PostMapping
    @RequirePermission("inventory.create")
    public ResponseEntity<Response> create(@Valid @RequestBody CreateRequest request) {
        var po = service.create(request);
        return ResponseEntity.status(HttpStatus.CREATED).body(Response.from(po, service.items(po.getId())));
    }

    @PostMapping("/{id}/goods-receipts")
    @RequirePermission("inventory.stock_in")
    public ResponseEntity<ReceiptResponse> receive(@PathVariable UUID id, @Valid @RequestBody ReceiptRequest request) {
        var receipt = service.receive(id, request);
        var po = service.get(id);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(new ReceiptResponse(receipt.getId(), id, receipt.getReceivedAt(), po.getStatus()));
    }

    @PostMapping("/{id}/cancel")
    @RequirePermission("inventory.update")
    public Response cancel(@PathVariable UUID id) {
        var po = service.cancel(id);
        return Response.from(po, service.items(po.getId()));
    }

    @PatchMapping("/{id}/delay-reason")
    @RequirePermission("inventory.update")
    public Response setDelayReason(@PathVariable UUID id, @Valid @RequestBody DelayReasonRequest request) {
        var po = service.setDelayReason(id, request.reason());
        return Response.from(po, service.items(po.getId()));
    }
}
