package com.InventoryOps.payroll.dto;

import java.math.BigDecimal;
import java.util.List;

/** What Finance sees after pressing "pay this payroll". */
public record DisbursementResponse(
        Long payrollPeriodId,
        int periodMonth,
        int periodYear,
        String payoutBatchId,
        String batchStatus,
        int totalPayslips,
        int initiated,
        int failed,
        int skipped,
        BigDecimal totalAmount,
        List<Item> items
) {
    public record Item(
            String employeeId,
            String employeeName,
            String paymentIntentId,
            String paymentStatus,
            BigDecimal netPay,
            String failureReason
    ) {
    }
}
