package com.InventoryOps.payroll.dto;

import com.InventoryOps.payroll.enums.CalculationType;
import com.InventoryOps.payroll.enums.ComponentType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;

public record SalaryComponentRequest(
    @NotNull ComponentType componentType,
    @NotBlank String componentName,
    @NotNull CalculationType calculationType,
    @NotNull BigDecimal value
) {}
