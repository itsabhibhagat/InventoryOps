package com.InventoryOps.payroll.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

public record PayrollPeriodCreateRequest(
    @NotNull @Min(1) @Max(12) Integer month,
    @NotNull @Min(2000) Integer year
) {}
