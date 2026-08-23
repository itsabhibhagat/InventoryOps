package com.InventoryOps.payment.dto;

import com.InventoryOps.payment.enums.PaymentMode;
import com.InventoryOps.payment.enums.PaymentType;
import jakarta.validation.constraints.*;

import java.math.BigDecimal;

/**
 * Request to disburse one payment.
 *
 * <p>Note what is <em>absent</em>: {@code orgId}. The organization is taken from the gateway-injected
 * {@code X-Org-Id} header (Section 4) — accepting it in the body let any caller book a payment
 * against any tenant.
 *
 * <p>{@code idempotencyKey} is effectively mandatory in practice for salary payouts: it is the only
 * thing standing between a retried "process payroll" click and paying an employee twice. Payroll
 * sends {@code payslip-{id}}.
 */
public record CreatePaymentRequest(
        @NotNull(message = "Payment type is required") PaymentType type,
        @NotBlank(message = "Reference ID is required") String referenceId,
        @NotNull(message = "Amount is required")
        @DecimalMin(value = "0.01", message = "Amount must be positive") BigDecimal amount,
        String payeeEmployeeId,
        @NotBlank(message = "Payee name is required") String payeeName,
        @NotBlank(message = "Payee bank account is required") String payeeBankAccount,
        @NotBlank(message = "Payee bank name is required") String payeeBankName,
        @NotBlank(message = "Payee IFSC is required") String payeeIfsc,
        String idempotencyKey,
        String currency,
        PaymentMode paymentMode,
        String metadata
) {
}
