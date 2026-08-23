package com.InventoryOps.payment.dto;

import com.InventoryOps.payment.enums.PaymentMode;
import com.InventoryOps.payment.enums.PaymentType;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

import java.math.BigDecimal;
import java.util.List;

/**
 * One bulk salary disbursement — the shape an industrial payroll run actually needs: hundreds of
 * employees paid in a single authorised action, tracked as one batch.
 *
 * <p>{@code sourceReferenceId} (the payroll period id) is unique per organization, so re-sending the
 * same run is a safe no-op that returns the original batch rather than paying everyone a second time.
 */
public record BatchPayoutRequest(
        @NotBlank(message = "Source reference (e.g. payroll period id) is required")
        String sourceReferenceId,
        PaymentType type,
        String currency,
        PaymentMode paymentMode,
        @NotEmpty(message = "A payout batch must contain at least one item")
        @Size(max = 5000, message = "Split runs larger than 5000 items into multiple batches")
        @Valid List<Item> items
) {
    public record Item(
            @NotBlank(message = "Reference ID is required") String referenceId,
            String payeeEmployeeId,
            @NotBlank(message = "Payee name is required") String payeeName,
            @NotBlank(message = "Payee bank account is required") String payeeBankAccount,
            @NotBlank(message = "Payee bank name is required") String payeeBankName,
            @NotBlank(message = "Payee IFSC is required") String payeeIfsc,
            @NotNull @DecimalMin(value = "0.01", message = "Amount must be positive") BigDecimal amount,
            String idempotencyKey,
            String metadata
    ) {
        public BigDecimal amountOrZero() {
            return amount == null ? BigDecimal.ZERO : amount;
        }
    }
}
