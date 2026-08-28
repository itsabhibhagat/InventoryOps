package com.InventoryOps.payment.controller;

import com.InventoryOps.payment.dto.*;
import com.InventoryOps.payment.service.PaymentService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * Service-to-service payment API, called by Payroll (Section 14). Internal routes are never exposed
 * through the public gateway route table (Section 8); the organization still comes from the
 * gateway-style {@code X-Org-Id} header that the calling service propagates, never from the body.
 *
 * <p>Authenticated by {@link com.InventoryOps.payment.security.InternalServiceAuthFilter} — every
 * request under {@code /internal/v1/payments/**} is checked for a valid {@code Authorization:
 * Bearer <app.internal-service-token>} before it ever reaches a controller method here, the same
 * convention auth-service's {@code InternalOrganizationController} uses. This used to be missing
 * entirely: any caller who could reach this port could trigger real bank payouts with zero
 * credential, even though Payroll's own client already sent the token expecting it to be checked.
 */
@RestController
@RequestMapping("/internal/v1/payments")
@RequiredArgsConstructor
@Tag(name = "Internal Payment API", description = "Service-to-service payment endpoints called by Payroll")
public class InternalPaymentController {

    private final PaymentService paymentService;

    @PostMapping
    @Operation(summary = "Create a single payment",
            description = "Creates a payment intent and initiates the bank payout. Always send an "
                    + "idempotencyKey — it is what prevents a retry from paying an employee twice.")
    @ApiResponses({
            @ApiResponse(responseCode = "202", description = "Accepted"),
            @ApiResponse(responseCode = "401", description = "Missing or invalid internal service credential"),
            @ApiResponse(responseCode = "403", description = "Payment service disabled for this organization"),
            @ApiResponse(responseCode = "422", description = "Validation or processing error")
    })
    public ResponseEntity<CreatePaymentResponse> createPayment(@Valid @RequestBody CreatePaymentRequest request) {
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(paymentService.createPayment(request));
    }

    @PostMapping("/batch")
    @Operation(summary = "Disburse a salary batch",
            description = "Pays every item in one payroll run. Re-sending the same sourceReferenceId "
                    + "returns the original batch rather than paying again. Partial success is normal: "
                    + "individual items can fail without affecting the rest.")
    @ApiResponses({
            @ApiResponse(responseCode = "202", description = "Batch processed (see per-item results)"),
            @ApiResponse(responseCode = "401", description = "Missing or invalid internal service credential"),
            @ApiResponse(responseCode = "403", description = "Payment service disabled for this organization")
    })
    public ResponseEntity<BatchPayoutResponse> createBatchPayout(@Valid @RequestBody BatchPayoutRequest request) {
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(paymentService.createBatchPayout(request));
    }

    @GetMapping("/batch/{batchId}")
    @Operation(summary = "Get payout batch status with per-item results")
    public ResponseEntity<BatchPayoutResponse> getBatch(@PathVariable String batchId) {
        return ResponseEntity.ok(paymentService.getBatchStatus(batchId));
    }

    @GetMapping("/{paymentIntentId}")
    @Operation(summary = "Get payment status")
    public ResponseEntity<PaymentStatusResponse> getPaymentStatus(@PathVariable String paymentIntentId) {
        return ResponseEntity.ok(paymentService.getPaymentStatus(paymentIntentId));
    }

    @GetMapping("/reference/{referenceId}")
    @Operation(summary = "Get payments by source reference (e.g. payslip id)")
    public ResponseEntity<List<PaymentStatusResponse>> getByReference(@PathVariable String referenceId) {
        return ResponseEntity.ok(paymentService.getPaymentsByReference(referenceId));
    }
}
