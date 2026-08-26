package com.InventoryOps.employees.service;

import com.InventoryOps.employees.dto.*;
import com.InventoryOps.employees.entity.Employee;
import com.InventoryOps.employees.enums.Department;
import com.InventoryOps.employees.enums.EmploymentStatus;
import com.InventoryOps.employees.event.OutboxWriter;
import com.InventoryOps.employees.exception.*;
import com.InventoryOps.employees.repository.EmployeeRepository;
import com.InventoryOps.employees.security.RequirePermission;
import com.InventoryOps.employees.tenant.TenantContext;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;

@Service
@RequiredArgsConstructor
@Slf4j
@Transactional(readOnly = true)
public class EmployeeServiceImpl implements EmployeeService {

    private final EmployeeRepository employeeRepository;
    private final OutboxWriter outboxWriter;

    // Fallback counter for H2/tests where sequence doesn't exist
    private static final AtomicLong fallbackCounter = new AtomicLong(1000);

    @Override
    @Transactional
    @RequirePermission("employee.create")
    public EmployeeResponse createEmployee(EmployeeCreateRequest request) {
        UUID organizationId = TenantContext.getOrganizationId();
        if (employeeRepository.existsByOrganizationIdAndAadharNumber(organizationId, request.aadharNumber())) {
            throw new DuplicateAadharException(request.aadharNumber());
        }

        Employee employee = Employee.builder()
                .organizationId(organizationId)
                .firstName(request.firstName())
                .middleName(request.middleName())
                .lastName(request.lastName())
                .phoneNumber(request.phoneNumber())
                .address(request.address())
                .emergencyContactNumber(request.emergencyContactNumber())
                .department(request.department())
                .jobTitle(request.jobTitle())
                .workLocation(request.workLocation())
                .joiningDate(request.joiningDate() != null ? request.joiningDate() : LocalDate.now())
                .aadharNumber(request.aadharNumber())
                .panCardNumber(request.panCardNumber())
                .pfNumber(request.pfNumber())
                .pfUan(request.pfUan())
                .employmentStatus(EmploymentStatus.ACTIVE)
                .managerId(request.managerId())
                .bankAccountNumber(request.bankAccountNumber())
                .bankName(request.bankName())
                .ifscCode(request.ifscCode())
                .build();

        // Generate employee ID
        String empId = generateEmployeeId();
        employee.setEmployeeId(empId);

        Employee saved = employeeRepository.save(employee);
        log.info("Created employee: {}", saved.getEmployeeId());

        // Outbox write — same transaction as the row above (architecture doc Section 16/19).
        outboxWriter.append(organizationId, "Employee", saved.getEmployeeId(), "EmployeeCreated",
                employeePayload(saved));

        return EmployeeResponse.from(saved);
    }

    @Override
    @RequirePermission("employee.view")
    public EmployeeResponse getEmployeeByEmployeeId(String employeeId) {
        Employee employee = findByEmployeeIdOrThrow(employeeId);
        return EmployeeResponse.from(employee);
    }

    @Override
    @RequirePermission("employee.view")
    public Page<EmployeeResponse> getAllEmployees(Pageable pageable) {
        return employeeRepository.findByOrganizationId(TenantContext.getOrganizationId(), pageable)
                .map(EmployeeResponse::from);
    }

    @Override
    @RequirePermission("employee.view")
    public List<EmployeeResponse> getEmployeesByDepartment(Department department) {
        return employeeRepository
                .findByOrganizationIdAndDepartment(TenantContext.getOrganizationId(), department).stream()
                .map(EmployeeResponse::from).toList();
    }

    @Override
    @RequirePermission("employee.view")
    public List<EmployeeResponse> getEmployeesByStatus(EmploymentStatus status) {
        return employeeRepository
                .findByOrganizationIdAndEmploymentStatus(TenantContext.getOrganizationId(), status).stream()
                .map(EmployeeResponse::from).toList();
    }

    @Override
    @Transactional
    @RequirePermission("employee.update")
    public EmployeeResponse updateEmployee(String employeeId, EmployeeUpdateRequest request) {
        Employee employee = findByEmployeeIdOrThrow(employeeId);

        if (request.firstName() != null) employee.setFirstName(request.firstName());
        if (request.middleName() != null) employee.setMiddleName(request.middleName());
        if (request.lastName() != null) employee.setLastName(request.lastName());
        if (request.phoneNumber() != null) employee.setPhoneNumber(request.phoneNumber());
        if (request.address() != null) employee.setAddress(request.address());
        if (request.emergencyContactNumber() != null) employee.setEmergencyContactNumber(request.emergencyContactNumber());
        if (request.department() != null) employee.setDepartment(request.department());
        if (request.jobTitle() != null) employee.setJobTitle(request.jobTitle());
        if (request.workLocation() != null) employee.setWorkLocation(request.workLocation());
        if (request.joiningDate() != null) employee.setJoiningDate(request.joiningDate());
        if (request.panCardNumber() != null) employee.setPanCardNumber(request.panCardNumber());
        if (request.pfNumber() != null) employee.setPfNumber(request.pfNumber());
        if (request.pfUan() != null) employee.setPfUan(request.pfUan());
        if (request.managerId() != null) employee.setManagerId(request.managerId());
        if (request.bankAccountNumber() != null) employee.setBankAccountNumber(request.bankAccountNumber());
        if (request.bankName() != null) employee.setBankName(request.bankName());
        if (request.ifscCode() != null) employee.setIfscCode(request.ifscCode());

        Employee saved = employeeRepository.save(employee);
        log.info("Updated employee: {}", saved.getEmployeeId());

        outboxWriter.append(saved.getOrganizationId(), "Employee", saved.getEmployeeId(),
                "EmployeeUpdated", employeePayload(saved));

        return EmployeeResponse.from(saved);
    }

    @Override
    @Transactional
    @RequirePermission("employee.disable")
    public void deactivateEmployee(String employeeId) {
        Employee employee = findByEmployeeIdOrThrow(employeeId);
        employee.setEmploymentStatus(EmploymentStatus.TERMINATED);
        employeeRepository.save(employee);
        log.info("Deactivated employee: {}", employeeId);

        outboxWriter.append(employee.getOrganizationId(), "Employee", employeeId, "EmployeeDeactivated",
                Map.of("employeeId", employeeId, "deactivationDate", LocalDate.now().toString()));
    }

    @Override
    @Transactional
    @RequirePermission("employee.disable")
    public void deleteEmployee(String employeeId) {
        Employee employee = findByEmployeeIdOrThrow(employeeId);
        employeeRepository.delete(employee);
        log.info("Hard deleted employee: {}", employeeId);
    }

    @Override
    public EmployeeInternalResponse getEmployeeInternal(String employeeId) {
        Employee employee = findByEmployeeIdOrThrow(employeeId);
        return EmployeeInternalResponse.from(employee);
    }

    private Employee findByEmployeeIdOrThrow(String employeeId) {
        return employeeRepository
                .findByOrganizationIdAndEmployeeId(TenantContext.getOrganizationId(), employeeId)
                .orElseThrow(() -> new EmployeeNotFoundException(employeeId));
    }

    /** Shared payload shape for EmployeeCreated/EmployeeUpdated (architecture doc Section 34). */
    private Map<String, Object> employeePayload(Employee e) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("employeeId", e.getEmployeeId());
        payload.put("firstName", e.getFirstName());
        payload.put("lastName", e.getLastName());
        payload.put("department", e.getDepartment() != null ? e.getDepartment().name() : null);
        payload.put("designation", e.getJobTitle() != null ? e.getJobTitle().name() : null);
        payload.put("workLocation", e.getWorkLocation() != null ? e.getWorkLocation().name() : null);
        payload.put("joiningDate", e.getJoiningDate() != null ? e.getJoiningDate().toString() : null);
        payload.put("panNumber", e.getPanCardNumber());
        payload.put("pfNumber", e.getPfNumber());
        payload.put("pfUan", e.getPfUan());
        payload.put("bankAccountNumber", e.getBankAccountNumber());
        payload.put("bankName", e.getBankName());
        payload.put("ifscCode", e.getIfscCode());
        return payload;
    }

    private String generateEmployeeId() {
        try {
            Long seq = employeeRepository.getNextEmployeeIdSequence();
            return "EMP-" + seq;
        } catch (Exception e) {
            // Fallback for H2 or environments without the sequence
            log.warn("Could not get sequence value, using fallback counter", e);
            return "EMP-" + fallbackCounter.incrementAndGet();
        }
    }
}
