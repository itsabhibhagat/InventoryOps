package com.InventoryOps.payment.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;

public record RefundRequest(
    @NotNull @DecimalMin("0.01") BigDecimal amount,
    @NotBlank String reason
) {}
