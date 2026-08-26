package com.InventoryOps.employees.service;

import com.InventoryOps.employees.dto.EmployeeCreateRequest;
import com.InventoryOps.employees.dto.EmployeeResponse;
import com.InventoryOps.employees.dto.EmployeeUpdateRequest;
import com.InventoryOps.employees.entity.Employee;
import com.InventoryOps.employees.enums.Department;
import com.InventoryOps.employees.enums.EmploymentStatus;
import com.InventoryOps.employees.exception.DuplicateAadharException;
import com.InventoryOps.employees.exception.EmployeeNotFoundException;
import com.InventoryOps.employees.event.OutboxWriter;
import com.InventoryOps.employees.repository.EmployeeRepository;
import com.InventoryOps.employees.tenant.TenantTestSupport;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class EmployeeServiceTest {

    @BeforeEach
    void bindTenant() {
        // EmployeeServiceImpl now scopes every query by the organization on the request context
        // (Section 4), so tests have to provide one.
        TenantTestSupport.bind();
    }

    @AfterEach
    void clearTenant() {
        TenantTestSupport.clear();
    }


    @Mock
    private EmployeeRepository employeeRepository;

    @Mock
    private OutboxWriter outboxWriter;

    @InjectMocks
    private EmployeeServiceImpl employeeService;

    @Test
    void createEmployee_success() {
        EmployeeCreateRequest request = new EmployeeCreateRequest(
                "John", null, "Doe", "1234567890", "Address", "0987654321",
                Department.IT, null, null, LocalDate.now(), "AADHAR123", "PAN123",
                "PF123", "UAN123", null, null, null, null);
        
        when(employeeRepository.existsByOrganizationIdAndAadharNumber(TenantTestSupport.TEST_ORG_ID, "AADHAR123")).thenReturn(false);
        when(employeeRepository.getNextEmployeeIdSequence()).thenReturn(1001L);
        
        Employee saved = Employee.builder().id(1L).employeeId("EMP-1001").firstName("John").lastName("Doe").build();
        when(employeeRepository.save(any(Employee.class))).thenReturn(saved);

        EmployeeResponse response = employeeService.createEmployee(request);

        assertThat(response).isNotNull();
        assertThat(response.employeeId()).isEqualTo("EMP-1001");
        verify(outboxWriter).append(any(), any(), any(), any(), any());
    }

    @Test
    void createEmployee_duplicateAadhar_throws409() {
        EmployeeCreateRequest request = new EmployeeCreateRequest(
                "John", null, "Doe", "1234567890", "Address", "0987654321",
                Department.IT, null, null, LocalDate.now(), "DUP123", "PAN123",
                "PF123", "UAN123", null, null, null, null);
        
        when(employeeRepository.existsByOrganizationIdAndAadharNumber(TenantTestSupport.TEST_ORG_ID, "DUP123")).thenReturn(true);

        assertThatThrownBy(() -> employeeService.createEmployee(request))
                .isInstanceOf(DuplicateAadharException.class);
    }

    @Test
    void getEmployee_found() {
        Employee employee = Employee.builder().employeeId("EMP-1").build();
        when(employeeRepository.findByOrganizationIdAndEmployeeId(TenantTestSupport.TEST_ORG_ID, "EMP-1")).thenReturn(Optional.of(employee));
        
        EmployeeResponse response = employeeService.getEmployeeByEmployeeId("EMP-1");
        assertThat(response.employeeId()).isEqualTo("EMP-1");
    }

    @Test
    void getEmployee_notFound_throws404() {
        when(employeeRepository.findByOrganizationIdAndEmployeeId(TenantTestSupport.TEST_ORG_ID, "EMP-999")).thenReturn(Optional.empty());
        assertThatThrownBy(() -> employeeService.getEmployeeByEmployeeId("EMP-999"))
                .isInstanceOf(EmployeeNotFoundException.class);
    }

    @Test
    void updateEmployee_partialUpdate() {
        Employee employee = Employee.builder().employeeId("EMP-1").firstName("Old").build();
        when(employeeRepository.findByOrganizationIdAndEmployeeId(TenantTestSupport.TEST_ORG_ID, "EMP-1")).thenReturn(Optional.of(employee));
        when(employeeRepository.save(any())).thenReturn(employee);

        EmployeeUpdateRequest request = new EmployeeUpdateRequest("New", null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null);
        EmployeeResponse response = employeeService.updateEmployee("EMP-1", request);
        
        assertThat(response.firstName()).isEqualTo("New");
    }

    @Test
    void updateEmployee_notFound_throws404() {
        when(employeeRepository.findByOrganizationIdAndEmployeeId(TenantTestSupport.TEST_ORG_ID, "EMP-999")).thenReturn(Optional.empty());
        assertThatThrownBy(() -> employeeService.updateEmployee("EMP-999", new EmployeeUpdateRequest(null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null)))
                .isInstanceOf(EmployeeNotFoundException.class);
    }

    @Test
    void deactivateEmployee_success() {
        Employee employee = Employee.builder().employeeId("EMP-1").employmentStatus(EmploymentStatus.ACTIVE).build();
        when(employeeRepository.findByOrganizationIdAndEmployeeId(TenantTestSupport.TEST_ORG_ID, "EMP-1")).thenReturn(Optional.of(employee));
        
        employeeService.deactivateEmployee("EMP-1");
        
        assertThat(employee.getEmploymentStatus()).isEqualTo(EmploymentStatus.TERMINATED);
        verify(employeeRepository).save(employee);
        verify(outboxWriter).append(any(), any(), any(), any(), any());
    }

    @Test
    void deactivateEmployee_notFound_throws404() {
        when(employeeRepository.findByOrganizationIdAndEmployeeId(TenantTestSupport.TEST_ORG_ID, "EMP-999")).thenReturn(Optional.empty());
        assertThatThrownBy(() -> employeeService.deactivateEmployee("EMP-999"))
                .isInstanceOf(EmployeeNotFoundException.class);
    }

    @Test
    void deleteEmployee_success() {
        Employee employee = Employee.builder().employeeId("EMP-1").build();
        when(employeeRepository.findByOrganizationIdAndEmployeeId(TenantTestSupport.TEST_ORG_ID, "EMP-1")).thenReturn(Optional.of(employee));
        
        employeeService.deleteEmployee("EMP-1");
        
        verify(employeeRepository).delete(employee);
    }

    @Test
    void getAllEmployees_paginated() {
        Page<Employee> page = new PageImpl<>(List.of(Employee.builder().build()));
        when(employeeRepository.findByOrganizationId(eq(TenantTestSupport.TEST_ORG_ID), any(Pageable.class))).thenReturn(page);
        
        Page<EmployeeResponse> result = employeeService.getAllEmployees(Pageable.unpaged());
        assertThat(result.getContent()).hasSize(1);
    }

    @Test
    void getByDepartment_returnsFiltered() {
        when(employeeRepository.findByOrganizationIdAndDepartment(TenantTestSupport.TEST_ORG_ID, Department.IT)).thenReturn(List.of(Employee.builder().department(Department.IT).build()));
        List<EmployeeResponse> result = employeeService.getEmployeesByDepartment(Department.IT);
        assertThat(result).hasSize(1);
    }

    @Test
    void getByStatus_returnsFiltered() {
        when(employeeRepository.findByOrganizationIdAndEmploymentStatus(TenantTestSupport.TEST_ORG_ID, EmploymentStatus.ACTIVE)).thenReturn(List.of(Employee.builder().employmentStatus(EmploymentStatus.ACTIVE).build()));
        List<EmployeeResponse> result = employeeService.getEmployeesByStatus(EmploymentStatus.ACTIVE);
        assertThat(result).hasSize(1);
    }
}
