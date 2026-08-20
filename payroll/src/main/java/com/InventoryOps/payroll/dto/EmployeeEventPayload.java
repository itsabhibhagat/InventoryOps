package com.InventoryOps.payroll.dto;

import java.time.LocalDate;

public record EmployeeEventPayload(
    String employeeId,
    String firstName,
    String lastName,
    String department,
    String designation,
    String workLocation,
    LocalDate joiningDate,
    String panNumber,
    String pfNumber,
    String pfUan,
    String bankAccountNumber,
    String bankName,
    String ifscCode
) {}
