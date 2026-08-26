package com.InventoryOps.payment.dto;

import com.InventoryOps.payment.entity.PaymentIntent;
import java.math.BigDecimal;
import java.time.LocalDateTime;

public record CreatePaymentResponse(
    String paymentIntentId,
    String status,
    String providerType,
    String paymentMode,
    BigDecimal amount,
    String currency,
    String providerReference,
    LocalDateTime createdAt
) {
    public static CreatePaymentResponse from(PaymentIntent pi) {
        return new CreatePaymentResponse(
            pi.getPaymentIntentId(),
            pi.getStatus() != null ? pi.getStatus().name() : null,
            pi.getProviderType() != null ? pi.getProviderType().name() : null,
            pi.getPaymentMode() != null ? pi.getPaymentMode().name() : null,
            pi.getAmount(),
            pi.getCurrency(),
            pi.getProviderReference(),
            pi.getCreatedAt()
        );
    }
}
