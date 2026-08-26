package com.InventoryOps.payment.controller;

import com.InventoryOps.payment.dto.BatchPayoutResponse;
import com.InventoryOps.payment.dto.PaymentHistoryResponse;
import com.InventoryOps.payment.dto.PaymentStatusResponse;
import com.InventoryOps.payment.dto.RefundRequest;
import com.InventoryOps.payment.dto.RefundResponse;
import com.InventoryOps.payment.service.PaymentService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/payments")
@RequiredArgsConstructor
@Tag(name = "Payment Management", description = "Public payment status, history, and refund operations")
public class PaymentController {

    private final PaymentService paymentService;

    @GetMapping("/{paymentIntentId}")
    @Operation(summary = "Get payment status with transactions and refunds")
    public ResponseEntity<PaymentStatusResponse> getPaymentStatus(@PathVariable String paymentIntentId) {
        return ResponseEntity.ok(paymentService.getPaymentStatus(paymentIntentId));
    }

    @GetMapping("/history")
    @Operation(summary = "Get paginated payment history for the caller's organization",
            description = "The organization comes from the gateway-injected X-Org-Id header. It used "
                    + "to be an ?orgId= query parameter, which let any caller read any tenant's payments.")
    public ResponseEntity<Page<PaymentHistoryResponse>> getPaymentHistory(
            @PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable) {
        return ResponseEntity.ok(paymentService.getPaymentHistory(pageable));
    }

    @GetMapping("/batches/{batchId}")
    @Operation(summary = "Get a salary payout batch with per-employee results")
    public ResponseEntity<BatchPayoutResponse> getBatch(@PathVariable String batchId) {
        return ResponseEntity.ok(paymentService.getBatchStatus(batchId));
    }

    @PostMapping("/{paymentIntentId}/refund")
    @Operation(summary = "Initiate a refund for a completed payment")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Refund initiated"),
        @ApiResponse(responseCode = "404", description = "Payment not found"),
        @ApiResponse(responseCode = "422", description = "Unprocessable entity")
    })
    public ResponseEntity<RefundResponse> initiateRefund(
            @PathVariable String paymentIntentId,
            @Valid @RequestBody RefundRequest request) {
        return ResponseEntity.ok(paymentService.initiateRefund(paymentIntentId, request));
    }

    @GetMapping("/refunds/{refundId}")
    @Operation(summary = "Get refund status")
    public ResponseEntity<RefundResponse> getRefundStatus(@PathVariable String refundId) {
        return ResponseEntity.ok(paymentService.getRefundStatus(refundId));
    }
}
