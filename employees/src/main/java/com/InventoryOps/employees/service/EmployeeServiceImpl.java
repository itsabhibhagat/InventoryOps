package com.InventoryOps.employees.service;

import com.InventoryOps.employees.dto.*;
import com.InventoryOps.employees.entity.Employee;
import com.InventoryOps.employees.enums.Department;
import com.InventoryOps.employees.enums.EmploymentStatus;
import com.InventoryOps.employees.event.*;
import com.InventoryOps.employees.exception.*;
import com.InventoryOps.employees.repository.EmployeeRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.LocalDate;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

@Service
@RequiredArgsConstructor
@Slf4j
@Transactional(readOnly = true)
public class EmployeeServiceImpl implements EmployeeService {

    private final EmployeeRepository employeeRepository;
    private final ApplicationEventPublisher eventPublisher;
    
    // Fallback counter for H2/tests where sequence doesn't exist
    private static final AtomicLong fallbackCounter = new AtomicLong(1000);

    @Override
    @Transactional
    public EmployeeResponse createEmployee(EmployeeCreateRequest request) {
        if (employeeRepository.existsByAadharNumber(request.aadharNumber())) {
            throw new DuplicateAadharException(request.aadharNumber());
        }

        Employee employee = Employee.builder()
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

        // Publish domain event
        eventPublisher.publishEvent(new EmployeeCreatedEvent(
                this, saved.getEmployeeId(), saved.getFirstName(), saved.getLastName(),
                saved.getDepartment() != null ? saved.getDepartment().name() : null,
                saved.getJobTitle() != null ? saved.getJobTitle().name() : null,
                saved.getWorkLocation() != null ? saved.getWorkLocation().name() : null,
                saved.getJoiningDate(), saved.getPanCardNumber(), saved.getPfNumber(),
                saved.getPfUan(), saved.getBankAccountNumber(),
                saved.getBankName(), saved.getIfscCode()
        ));

        return EmployeeResponse.from(saved);
    }

    @Override
    public EmployeeResponse getEmployeeByEmployeeId(String employeeId) {
        Employee employee = findByEmployeeIdOrThrow(employeeId);
        return EmployeeResponse.from(employee);
    }

    @Override
    public Page<EmployeeResponse> getAllEmployees(Pageable pageable) {
        return employeeRepository.findAll(pageable).map(EmployeeResponse::from);
    }

    @Override
    public List<EmployeeResponse> getEmployeesByDepartment(Department department) {
        return employeeRepository.findByDepartment(department).stream()
                .map(EmployeeResponse::from).toList();
    }

    @Override
    public List<EmployeeResponse> getEmployeesByStatus(EmploymentStatus status) {
        return employeeRepository.findByEmploymentStatus(status).stream()
                .map(EmployeeResponse::from).toList();
    }

    @Override
    @Transactional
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

        eventPublisher.publishEvent(new EmployeeUpdatedEvent(
                this, saved.getEmployeeId(), saved.getFirstName(), saved.getLastName(),
                saved.getDepartment() != null ? saved.getDepartment().name() : null,
                saved.getJobTitle() != null ? saved.getJobTitle().name() : null,
                saved.getWorkLocation() != null ? saved.getWorkLocation().name() : null,
                saved.getJoiningDate(), saved.getPanCardNumber(), saved.getPfNumber(),
                saved.getPfUan(), saved.getBankAccountNumber(),
                saved.getBankName(), saved.getIfscCode()
        ));

        return EmployeeResponse.from(saved);
    }

    @Override
    @Transactional
    public void deactivateEmployee(String employeeId) {
        Employee employee = findByEmployeeIdOrThrow(employeeId);
        employee.setEmploymentStatus(EmploymentStatus.TERMINATED);
        employeeRepository.save(employee);
        log.info("Deactivated employee: {}", employeeId);

        eventPublisher.publishEvent(new EmployeeDeactivatedEvent(
                this, employeeId, LocalDate.now()
        ));
    }

    @Override
    @Transactional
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
        return employeeRepository.findByEmployeeId(employeeId)
                .orElseThrow(() -> new EmployeeNotFoundException(employeeId));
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
