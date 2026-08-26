package com.InventoryOps.payroll.service;

import com.InventoryOps.payroll.dto.DeactivationEventPayload;
import com.InventoryOps.payroll.dto.EmployeeEventPayload;
import com.InventoryOps.payroll.entity.*;
import com.InventoryOps.payroll.enums.EmployeeRefStatus;
import com.InventoryOps.payroll.enums.PayrollStatus;
import com.InventoryOps.payroll.repository.*;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
public class EmployeeRefSyncService {

    private final EmployeeRefRepository employeeRefRepository;
    private final SalaryStructureRepository salaryStructureRepository;
    private final PayrollPeriodRepository payrollPeriodRepository;
    private final PayslipRepository payslipRepository;

    @Transactional
    public void handleEmployeeCreated(UUID organizationId, EmployeeEventPayload payload) {
        log.info("Handling EmployeeCreated event for: {} (org {})", payload.employeeId(), organizationId);

        if (employeeRefRepository.existsByOrganizationIdAndEmployeeId(organizationId, payload.employeeId())) {
            log.warn("EmployeeRef already exists for: {}, updating instead", payload.employeeId());
            handleEmployeeUpdated(organizationId, payload);
            return;
        }

        EmployeeRef ref = EmployeeRef.builder()
                .organizationId(organizationId)
                .employeeId(payload.employeeId())
                .firstName(payload.firstName())
                .lastName(payload.lastName())
                .department(payload.department())
                .designation(payload.designation())
                .workLocation(payload.workLocation())
                .joiningDate(payload.joiningDate())
                .panNumber(payload.panNumber())
                .pfNumber(payload.pfNumber())
                .pfUan(payload.pfUan())
                .status(EmployeeRefStatus.ACTIVE)
                .bankAccountNumber(payload.bankAccountNumber())
                .bankName(payload.bankName())
                .ifscCode(payload.ifscCode())
                .lastSyncedAt(LocalDateTime.now())
                .build();
        employeeRefRepository.save(ref);
        log.info("Created EmployeeRef for: {}", payload.employeeId());
    }

    @Transactional
    public void handleEmployeeUpdated(UUID organizationId, EmployeeEventPayload payload) {
        log.info("Handling EmployeeUpdated event for: {} (org {})", payload.employeeId(), organizationId);

        EmployeeRef ref = employeeRefRepository
                .findByOrganizationIdAndEmployeeId(organizationId, payload.employeeId())
                .orElseGet(() -> {
                    log.warn("EmployeeRef not found for update, creating: {}", payload.employeeId());
                    return EmployeeRef.builder()
                            .organizationId(organizationId)
                            .employeeId(payload.employeeId())
                            .status(EmployeeRefStatus.ACTIVE)
                            .lastSyncedAt(LocalDateTime.now())
                            .build();
                });

        if (payload.firstName() != null) ref.setFirstName(payload.firstName());
        if (payload.lastName() != null) ref.setLastName(payload.lastName());
        if (payload.department() != null) ref.setDepartment(payload.department());
        if (payload.designation() != null) ref.setDesignation(payload.designation());
        if (payload.workLocation() != null) ref.setWorkLocation(payload.workLocation());
        if (payload.joiningDate() != null) ref.setJoiningDate(payload.joiningDate());
        if (payload.panNumber() != null) ref.setPanNumber(payload.panNumber());
        if (payload.pfNumber() != null) ref.setPfNumber(payload.pfNumber());
        if (payload.pfUan() != null) ref.setPfUan(payload.pfUan());
        if (payload.bankAccountNumber() != null) ref.setBankAccountNumber(payload.bankAccountNumber());
        if (payload.bankName() != null) ref.setBankName(payload.bankName());
        if (payload.ifscCode() != null) ref.setIfscCode(payload.ifscCode());
        ref.setLastSyncedAt(LocalDateTime.now());

        employeeRefRepository.save(ref);
        log.info("Updated EmployeeRef for: {}", payload.employeeId());
    }

    @Transactional
    public void handleEmployeeDeactivated(UUID organizationId, DeactivationEventPayload payload) {
        log.info("Handling EmployeeDeactivated event for: {} (org {})", payload.employeeId(), organizationId);

        EmployeeRef ref = employeeRefRepository
                .findByOrganizationIdAndEmployeeId(organizationId, payload.employeeId())
                .orElseThrow(() -> new RuntimeException("EmployeeRef not found: " + payload.employeeId()));

        // 1. Set status to TERMINATED
        ref.setStatus(EmployeeRefStatus.TERMINATED);
        ref.setLastSyncedAt(LocalDateTime.now());
        employeeRefRepository.save(ref);

        // 2. Find current in-progress payroll periods and prorate
        LocalDate deactivationDate = payload.deactivationDate() != null
                ? payload.deactivationDate() : LocalDate.now();

        List<PayrollPeriod> inProgressPeriods = payrollPeriodRepository
                .findByOrganizationIdAndStatus(organizationId, PayrollStatus.IN_PROGRESS);

        for (PayrollPeriod period : inProgressPeriods) {
            payslipRepository.findByPayrollPeriodAndEmployeeRef(period, ref)
                    .ifPresent(payslip -> {
                        if (!payslip.isLocked()) {
                            proratePayslip(payslip, period, deactivationDate);
                        }
                    });
        }

        // Also check CALCULATED periods (not yet approved)
        List<PayrollPeriod> calculatedPeriods = payrollPeriodRepository
                .findByOrganizationIdAndStatus(organizationId, PayrollStatus.CALCULATED);

        for (PayrollPeriod period : calculatedPeriods) {
            payslipRepository.findByPayrollPeriodAndEmployeeRef(period, ref)
                    .ifPresent(payslip -> {
                        if (!payslip.isLocked()) {
                            proratePayslip(payslip, period, deactivationDate);
                        }
                    });
        }

        log.info("Deactivated EmployeeRef and prorated payslips for: {}", payload.employeeId());
    }

    private void proratePayslip(Payslip payslip, PayrollPeriod period, LocalDate deactivationDate) {
        long totalDays = ChronoUnit.DAYS.between(period.getStartDate(), period.getEndDate()) + 1;

        LocalDate effectiveEnd = deactivationDate.isBefore(period.getEndDate())
                ? deactivationDate : period.getEndDate();
        long daysWorked = Math.max(0,
                ChronoUnit.DAYS.between(period.getStartDate(), effectiveEnd) + 1);

        if (daysWorked <= 0) {
            // Zero out
            payslip.setGrossEarnings(BigDecimal.ZERO);
            payslip.setTotalDeductions(BigDecimal.ZERO);
            payslip.setNetPay(BigDecimal.ZERO);
            payslip.setProratedDays(0);
            payslip.setProrated(true);
            payslip.setLocked(true);
            payslipRepository.save(payslip);
            return;
        }

        if (daysWorked >= totalDays) {
            // Full period, just lock
            payslip.setLocked(true);
            payslipRepository.save(payslip);
            return;
        }

        BigDecimal ratio = BigDecimal.valueOf(daysWorked)
                .divide(BigDecimal.valueOf(totalDays), 10, RoundingMode.HALF_UP);

        payslip.setGrossEarnings(payslip.getGrossEarnings().multiply(ratio).setScale(2, RoundingMode.HALF_UP));
        payslip.setTotalDeductions(payslip.getTotalDeductions().multiply(ratio).setScale(2, RoundingMode.HALF_UP));
        payslip.setNetPay(payslip.getGrossEarnings().subtract(payslip.getTotalDeductions()));
        payslip.setProrated(true);
        payslip.setProratedDays((int) daysWorked);
        payslip.setLocked(true);

        payslipRepository.save(payslip);
        log.info("Prorated payslip for {} - {}/{} days worked",
                payslip.getEmployeeRef().getEmployeeId(), daysWorked, totalDays);
    }
}
