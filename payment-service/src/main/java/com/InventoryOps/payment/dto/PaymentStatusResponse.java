package com.InventoryOps.payment.dto;

import com.InventoryOps.payment.entity.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

public record PaymentStatusResponse(
    String paymentIntentId,
    String paymentType,
    String referenceId,
    java.util.UUID organizationId,
    String payeeEmployeeId,
    String payeeName,
    BigDecimal amount,
    String currency,
    String status,
    String providerType,
    String paymentMode,
    String providerReference,
    String failureReason,
    LocalDateTime createdAt,
    LocalDateTime updatedAt,
    LocalDateTime completedAt,
    List<TransactionDetail> transactions,
    List<RefundDetail> refunds
) {
    public record TransactionDetail(
        String transactionId,
        String status,
        BigDecimal amount,
        String paymentMode,
        int attemptNumber,
        String providerReference,
        String failureReason,
        LocalDateTime createdAt,
        LocalDateTime completedAt
    ) {
        public static TransactionDetail from(PaymentTransaction txn) {
            return new TransactionDetail(
                txn.getTransactionId(), 
                txn.getStatus() != null ? txn.getStatus().name() : null, 
                txn.getAmount(),
                txn.getPaymentMode() != null ? txn.getPaymentMode().name() : null,
                txn.getAttemptNumber(), txn.getProviderReference(),
                txn.getFailureReason(), txn.getCreatedAt(), txn.getCompletedAt()
            );
        }
    }

    public record RefundDetail(
        String refundId,
        BigDecimal amount,
        String reason,
        String status,
        String providerRefundReference,
        LocalDateTime createdAt,
        LocalDateTime completedAt
    ) {
        public static RefundDetail from(PaymentRefund refund) {
            return new RefundDetail(
                refund.getRefundId(), refund.getAmount(), refund.getReason(),
                refund.getStatus() != null ? refund.getStatus().name() : null, 
                refund.getProviderRefundReference(),
                refund.getCreatedAt(), refund.getCompletedAt()
            );
        }
    }

    public static PaymentStatusResponse from(PaymentIntent pi) {
        return new PaymentStatusResponse(
            pi.getPaymentIntentId(), 
            pi.getPaymentType() != null ? pi.getPaymentType().name() : null,
            pi.getReferenceId(), pi.getOrganizationId(), pi.getPayeeEmployeeId(),
            pi.getPayeeName(), pi.getAmount(), pi.getCurrency(),
            pi.getStatus() != null ? pi.getStatus().name() : null, 
            pi.getProviderType() != null ? pi.getProviderType().name() : null,
            pi.getPaymentMode() != null ? pi.getPaymentMode().name() : null,
            pi.getProviderReference(), pi.getFailureReason(),
            pi.getCreatedAt(), pi.getUpdatedAt(), pi.getCompletedAt(),
            pi.getTransactions() != null ? pi.getTransactions().stream().map(TransactionDetail::from).toList() : List.of(),
            pi.getRefunds() != null ? pi.getRefunds().stream().map(RefundDetail::from).toList() : List.of()
        );
    }
}
