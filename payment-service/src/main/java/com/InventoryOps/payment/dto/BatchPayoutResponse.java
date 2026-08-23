package com.InventoryOps.payment.dto;

import com.InventoryOps.payment.entity.PayoutBatch;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/**
 * Result of a bulk payout. Partial success is reported, not thrown: in a 500-person salary run a
 * handful of stale bank accounts must not roll back the 495 payments that went through.
 */
public record BatchPayoutResponse(
        String batchId,
        String sourceReferenceId,
        String status,
        int totalItems,
        int succeededItems,
        int failedItems,
        BigDecimal totalAmount,
        String currency,
        LocalDateTime createdAt,
        LocalDateTime completedAt,
        List<ItemResult> items
) {
    public record ItemResult(
            String referenceId,
            String payeeEmployeeId,
            String paymentIntentId,
            String status,
            BigDecimal amount,
            String failureReason
    ) {
    }

    public static BatchPayoutResponse from(PayoutBatch batch, List<ItemResult> items) {
        return new BatchPayoutResponse(
                batch.getBatchId(), batch.getSourceReferenceId(),
                batch.getStatus() != null ? batch.getStatus().name() : null,
                batch.getTotalItems(), batch.getSucceededItems(), batch.getFailedItems(),
                batch.getTotalAmount(), batch.getCurrency(),
                batch.getCreatedAt(), batch.getCompletedAt(), items);
    }
}
