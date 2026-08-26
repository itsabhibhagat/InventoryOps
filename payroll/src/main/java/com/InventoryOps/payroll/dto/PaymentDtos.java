package com.InventoryOps.payroll.dto;

import java.math.BigDecimal;
import java.util.List;

/**
 * Wire shapes for the Payroll -> Payment call (Section 14). Kept as a small, explicit contract
 * rather than a shared library: the two services are meant to be independently deployable, and a
 * shared DTO jar is the usual first step to accidentally coupling them.
 */
public final class PaymentDtos {

    private PaymentDtos() {
    }

    /** One employee's salary payment inside a batch. */
    public record BatchItem(
            String referenceId,
            String payeeEmployeeId,
            String payeeName,
            String payeeBankAccount,
            String payeeBankName,
            String payeeIfsc,
            BigDecimal amount,
            String idempotencyKey,
            String metadata
    ) {
    }

    public record BatchRequest(
            String sourceReferenceId,
            String type,
            String currency,
            String paymentMode,
            List<BatchItem> items
    ) {
    }

    public record ItemResult(
            String referenceId,
            String payeeEmployeeId,
            String paymentIntentId,
            String status,
            BigDecimal amount,
            String failureReason
    ) {
    }

    public record BatchResponse(
            String batchId,
            String sourceReferenceId,
            String status,
            int totalItems,
            int succeededItems,
            int failedItems,
            BigDecimal totalAmount,
            String currency,
            List<ItemResult> items
    ) {
    }
}
