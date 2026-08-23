package com.InventoryOps.payment.enums;

/**
 * Lifecycle of a bulk salary payout batch (an industrial payroll run pays hundreds of employees in
 * one action). PARTIALLY_COMPLETED is a first-class outcome, not an error: in bank payouts some
 * items legitimately fail (closed account, wrong IFSC) while the rest settle.
 */
public enum PayoutBatchStatus {
    CREATED, PROCESSING, COMPLETED, PARTIALLY_COMPLETED, FAILED
}
