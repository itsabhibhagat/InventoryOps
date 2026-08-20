package com.InventoryOps.payroll.dto;

import com.InventoryOps.payroll.entity.PayrollPeriod;
import java.time.LocalDate;
import java.time.LocalDateTime;

public record PayrollPeriodResponse(
    Long id,
    int periodMonth,
    int periodYear,
    LocalDate startDate,
    LocalDate endDate,
    String status,
    LocalDateTime processedAt
) {
    public static PayrollPeriodResponse from(PayrollPeriod p) {
        return new PayrollPeriodResponse(
            p.getId(), p.getPeriodMonth(), p.getPeriodYear(),
            p.getStartDate(), p.getEndDate(), p.getStatus().name(),
            p.getProcessedAt()
        );
    }
}
