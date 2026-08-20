package com.InventoryOps.employees.dto;

import com.InventoryOps.employees.entity.Employee;
import com.InventoryOps.employees.enums.*;
import java.time.LocalDate;

public record EmployeeInternalResponse(
    String employeeId,
    String firstName,
    String lastName,
    Department department,
    JobTitle jobTitle,
    WorkLocation workLocation,
    EmploymentStatus employmentStatus,
    LocalDate joiningDate,
    String panCardNumber,
    String pfNumber,
    String pfUan,
    String bankAccountNumber,
    String bankName,
    String ifscCode
) {
    public static EmployeeInternalResponse from(Employee e) {
        return new EmployeeInternalResponse(
            e.getEmployeeId(), e.getFirstName(), e.getLastName(),
            e.getDepartment(), e.getJobTitle(), e.getWorkLocation(),
            e.getEmploymentStatus(), e.getJoiningDate(),
            e.getPanCardNumber(), e.getPfNumber(), e.getPfUan(),
            e.getBankAccountNumber(), e.getBankName(), e.getIfscCode()
        );
    }
}
