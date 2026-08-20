package com.InventoryOps.employees.dto;

import com.InventoryOps.employees.entity.Employee;
import com.InventoryOps.employees.enums.*;
import java.time.LocalDate;
import java.time.LocalDateTime;

public record EmployeeResponse(
    Long id,
    String employeeId,
    String firstName,
    String middleName,
    String lastName,
    String phoneNumber,
    String address,
    String emergencyContactNumber,
    Department department,
    JobTitle jobTitle,
    WorkLocation workLocation,
    LocalDate joiningDate,
    String aadharNumber,
    String panCardNumber,
    String pfNumber,
    String pfUan,
    EmploymentStatus employmentStatus,
    Long managerId,
    String bankAccountNumber,
    String bankName,
    String ifscCode,
    LocalDateTime createdAt,
    LocalDateTime updatedAt
) {
    public static EmployeeResponse from(Employee e) {
        return new EmployeeResponse(
            e.getId(), e.getEmployeeId(), e.getFirstName(), e.getMiddleName(),
            e.getLastName(), e.getPhoneNumber(), e.getAddress(),
            e.getEmergencyContactNumber(), e.getDepartment(), e.getJobTitle(),
            e.getWorkLocation(), e.getJoiningDate(), e.getAadharNumber(),
            e.getPanCardNumber(), e.getPfNumber(), e.getPfUan(),
            e.getEmploymentStatus(), e.getManagerId(),
            e.getBankAccountNumber(), e.getBankName(), e.getIfscCode(),
            e.getCreatedAt(), e.getUpdatedAt()
        );
    }
}
