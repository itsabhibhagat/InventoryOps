package com.company.inventory_service.web;

import com.company.inventory_service.dto.InventoryTransactionDtos.AdjustmentRequest;
import com.company.inventory_service.dto.InventoryTransactionDtos.Response;
import com.company.inventory_service.dto.InventoryTransactionDtos.StockInRequest;
import com.company.inventory_service.dto.InventoryTransactionDtos.StockOutRequest;
import com.company.inventory_service.dto.InventoryTransactionDtos.TransferRequest;
import com.company.inventory_service.exception.Exceptions;
import com.company.inventory_service.idempotency.IdempotencyService;
import com.company.inventory_service.security.RequirePermission;
import com.company.inventory_service.service.InventoryTransactionService;
import jakarta.validation.Valid;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/inventory")
public class InventoryTransactionController {

    private final InventoryTransactionService service;
    private final IdempotencyService idempotencyService;

    public InventoryTransactionController(InventoryTransactionService service, IdempotencyService idempotencyService) {
        this.service = service;
        this.idempotencyService = idempotencyService;
    }

    @PostMapping("/stock-in")
    @RequirePermission("inventory.stock_in")
    public ResponseEntity<Response> stockIn(@Valid @RequestBody StockInRequest request,
                                             @RequestHeader("Idempotency-Key") String idempotencyKey) {
        var result = idempotencyService.execute("stock-in", idempotencyKey, request, Response.class,
                () -> Response.from(service.stockIn(request)));
        return respond(result);
    }

    /**
     * Returns an array, not a single object: a batch-tracked product's stock-out can be satisfied
     * by more than one batch (FEFO), producing one ledger row — and one Response — per batch drawn
     * from. A non-batch-tracked product still always returns a single-element array.
     */
    @PostMapping("/stock-out")
    @RequirePermission("inventory.stock_out")
    public ResponseEntity<Response[]> stockOut(@Valid @RequestBody StockOutRequest request,
                                                @RequestHeader("Idempotency-Key") String idempotencyKey) {
        var result = idempotencyService.execute("stock-out", idempotencyKey, request, Response[].class,
                () -> service.stockOut(request).stream().map(Response::from).toArray(Response[]::new));
        return respondArray(result);
    }

    @PostMapping("/transfer")
    @RequirePermission("inventory.transfer")
    public ResponseEntity<Response> transfer(@Valid @RequestBody TransferRequest request,
                                              @RequestHeader("Idempotency-Key") String idempotencyKey) {
        var result = idempotencyService.execute("transfer", idempotencyKey, request, Response.class,
                () -> Response.from(service.transfer(request)));
        return respond(result);
    }

    @PostMapping("/adjustment")
    @RequirePermission("inventory.adjust")
    public ResponseEntity<Response> adjust(@Valid @RequestBody AdjustmentRequest request,
                                            @RequestHeader("Idempotency-Key") String idempotencyKey) {
        var result = idempotencyService.execute("adjustment", idempotencyKey, request, Response.class,
                () -> Response.from(service.adjust(request)));
        return respond(result);
    }

    @GetMapping("/products/{productId}/locations/{locationId}/transactions")
    @RequirePermission("inventory.view")
    public Page<Response> history(@PathVariable UUID productId, @PathVariable UUID locationId, Pageable pageable) {
        return service.history(productId, locationId, pageable).map(Response::from);
    }

    private ResponseEntity<Response> respond(IdempotencyService.IdempotentResult<Response> result) {
        if (result.body() == null) {
            throw Exceptions.validation("Unexpected empty result");
        }
        return ResponseEntity.status(HttpStatus.CREATED).body(result.body());
    }

    private ResponseEntity<Response[]> respondArray(IdempotencyService.IdempotentResult<Response[]> result) {
        if (result.body() == null) {
            throw Exceptions.validation("Unexpected empty result");
        }
        return ResponseEntity.status(HttpStatus.CREATED).body(result.body());
    }
}
