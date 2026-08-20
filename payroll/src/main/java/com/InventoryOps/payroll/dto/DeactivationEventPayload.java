package com.InventoryOps.payroll.dto;

import java.time.LocalDate;

public record DeactivationEventPayload(
    String employeeId,
    LocalDate deactivationDate
) {}
