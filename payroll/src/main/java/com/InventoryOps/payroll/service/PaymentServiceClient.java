package com.InventoryOps.payroll.service;

import com.InventoryOps.payroll.dto.PaymentDtos;

public interface PaymentServiceClient {

    /** Disburses a whole payroll run. Idempotent on {@code sourceReferenceId}. */
    PaymentDtos.BatchResponse createBatchPayout(PaymentDtos.BatchRequest request);
}
