package com.InventoryOps.payment.service;

import com.InventoryOps.payment.dto.*;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.List;

public interface PaymentService {

    CreatePaymentResponse createPayment(CreatePaymentRequest request);

    /** Bulk salary disbursement for one payroll run. Partial success is a normal outcome. */
    BatchPayoutResponse createBatchPayout(BatchPayoutRequest request);

    BatchPayoutResponse getBatchStatus(String batchId);

    PaymentStatusResponse getPaymentStatus(String paymentIntentId);

    List<PaymentStatusResponse> getPaymentsByReference(String referenceId);

    Page<PaymentHistoryResponse> getPaymentHistory(Pageable pageable);

    void handleProviderWebhook(String providerPayoutId, String status, String failureReason);

    RefundResponse initiateRefund(String paymentIntentId, RefundRequest request);

    RefundResponse getRefundStatus(String refundId);
}
