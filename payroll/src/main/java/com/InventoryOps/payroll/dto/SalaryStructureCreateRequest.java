package com.InventoryOps.payroll.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

public record SalaryStructureCreateRequest(
    @NotBlank String employeeId,
    @NotNull BigDecimal basicSalary,
    @NotNull LocalDate effectiveFrom,
    LocalDate effectiveTo,
    @Valid List<SalaryComponentRequest> components
) {}
