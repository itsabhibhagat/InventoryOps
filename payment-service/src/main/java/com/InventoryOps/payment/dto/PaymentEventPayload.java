package com.InventoryOps.payment.dto;

import com.InventoryOps.payment.entity.PaymentIntent;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;

public record PaymentEventPayload(
    String paymentIntentId, String paymentType, String referenceId,
    UUID organizationId, String payeeEmployeeId, BigDecimal amount,
    String currency, String status, String providerType,
    String paymentMode, String providerReference,
    String failureReason, String batchId, LocalDateTime completedAt
) {
    public static PaymentEventPayload from(PaymentIntent pi) {
        return new PaymentEventPayload(
            pi.getPaymentIntentId(),
            pi.getPaymentType() != null ? pi.getPaymentType().name() : null,
            pi.getReferenceId(),
            pi.getOrganizationId(),
            pi.getPayeeEmployeeId(),
            pi.getAmount(),
            pi.getCurrency(),
            pi.getStatus() != null ? pi.getStatus().name() : null,
            pi.getProviderType() != null ? pi.getProviderType().name() : null,
            pi.getPaymentMode() != null ? pi.getPaymentMode().name() : null,
            pi.getProviderReference(),
            pi.getFailureReason(),
            pi.getPayoutBatch() != null ? pi.getPayoutBatch().getBatchId() : null,
            pi.getCompletedAt()
        );
    }
}
