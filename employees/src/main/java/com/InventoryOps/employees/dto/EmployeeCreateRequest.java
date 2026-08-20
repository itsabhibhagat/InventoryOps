package com.InventoryOps.employees.dto;

import com.InventoryOps.employees.enums.*;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;

public record EmployeeCreateRequest(
    @NotBlank(message = "First name is required")
    @Size(max = 100)
    String firstName,
    
    @Size(max = 100)
    String middleName,
    
    @Size(max = 100)
    String lastName,
    
    @Size(max = 20)
    String phoneNumber,
    
    String address,
    
    @Size(max = 20)
    String emergencyContactNumber,
    
    Department department,
    JobTitle jobTitle,
    WorkLocation workLocation,
    LocalDate joiningDate,
    
    @NotBlank(message = "Aadhar number is required")
    @Size(max = 20)
    String aadharNumber,
    
    @Size(max = 20)
    String panCardNumber,
    
    @Size(max = 50)
    String pfNumber,
    
    @Size(max = 50)
    String pfUan,
    
    Long managerId,
    
    @Size(max = 50)
    String bankAccountNumber,
    
    @Size(max = 100)
    String bankName,
    
    @Size(max = 20)
    String ifscCode
) {}
