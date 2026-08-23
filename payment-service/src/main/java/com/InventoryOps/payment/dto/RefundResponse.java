package com.InventoryOps.payment.dto;

import com.InventoryOps.payment.entity.PaymentRefund;
import java.math.BigDecimal;
import java.time.LocalDateTime;

public record RefundResponse(
    String refundId, 
    String paymentIntentId, 
    BigDecimal amount,
    String reason, 
    String status, 
    String providerRefundReference,
    LocalDateTime createdAt, 
    LocalDateTime completedAt
) {
    public static RefundResponse from(PaymentRefund r, String paymentIntentId) {
        return new RefundResponse(
            r.getRefundId(),
            paymentIntentId,
            r.getAmount(),
            r.getReason(),
            r.getStatus() != null ? r.getStatus().name() : null,
            r.getProviderRefundReference(),
            r.getCreatedAt(),
            r.getCompletedAt()
        );
    }

    public static RefundResponse from(PaymentRefund r) {
        return from(r, r.getPaymentIntent() != null ? r.getPaymentIntent().getPaymentIntentId() : null);
    }
}
