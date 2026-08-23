package com.InventoryOps.payment.dto;

import com.InventoryOps.payment.entity.PaymentIntent;
import java.math.BigDecimal;
import java.time.LocalDateTime;

public record PaymentHistoryResponse(
    String paymentIntentId, 
    String paymentType, 
    String referenceId,
    String payeeName, 
    BigDecimal amount, 
    String currency, 
    String status,
    String providerType, 
    String paymentMode, 
    LocalDateTime createdAt, 
    LocalDateTime completedAt
) {
    public static PaymentHistoryResponse from(PaymentIntent pi) {
        return new PaymentHistoryResponse(
            pi.getPaymentIntentId(),
            pi.getPaymentType() != null ? pi.getPaymentType().name() : null,
            pi.getReferenceId(),
            pi.getPayeeName(),
            pi.getAmount(),
            pi.getCurrency(),
            pi.getStatus() != null ? pi.getStatus().name() : null,
            pi.getProviderType() != null ? pi.getProviderType().name() : null,
            pi.getPaymentMode() != null ? pi.getPaymentMode().name() : null,
            pi.getCreatedAt(),
            pi.getCompletedAt()
        );
    }
}
