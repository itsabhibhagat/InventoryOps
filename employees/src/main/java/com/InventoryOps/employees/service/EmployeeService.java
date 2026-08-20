package com.InventoryOps.employees.service;

import com.InventoryOps.employees.dto.*;
import com.InventoryOps.employees.enums.Department;
import com.InventoryOps.employees.enums.EmploymentStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import java.util.List;

public interface EmployeeService {
    EmployeeResponse createEmployee(EmployeeCreateRequest request);
    EmployeeResponse getEmployeeByEmployeeId(String employeeId);
    Page<EmployeeResponse> getAllEmployees(Pageable pageable);
    List<EmployeeResponse> getEmployeesByDepartment(Department department);
    List<EmployeeResponse> getEmployeesByStatus(EmploymentStatus status);
    EmployeeResponse updateEmployee(String employeeId, EmployeeUpdateRequest request);
    void deactivateEmployee(String employeeId);
    void deleteEmployee(String employeeId);
    EmployeeInternalResponse getEmployeeInternal(String employeeId);
}
