package com.InventoryOps.payroll.dto;

import java.math.BigDecimal;

public record PayrollSummaryResponse(
    Long periodId,
    int periodMonth,
    int periodYear,
    String status,
    int totalEmployees,
    BigDecimal totalGrossEarnings,
    BigDecimal totalDeductions,
    BigDecimal totalNetPay
) {}
