package com.InventoryOps.payroll.service;

import com.InventoryOps.payroll.dto.DeactivationEventPayload;
import com.InventoryOps.payroll.dto.EmployeeEventPayload;
import com.InventoryOps.payroll.entity.*;
import com.InventoryOps.payroll.enums.EmployeeRefStatus;
import com.InventoryOps.payroll.enums.PayrollStatus;
import com.InventoryOps.payroll.repository.*;
import com.InventoryOps.payroll.tenant.TenantTestSupport;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class EmployeeRefSyncServiceTest {

    @Mock
    private EmployeeRefRepository employeeRefRepository;

    @Mock
    private SalaryStructureRepository salaryStructureRepository;

    @Mock
    private PayrollPeriodRepository payrollPeriodRepository;

    @Mock
    private PayslipRepository payslipRepository;

    @InjectMocks
    private EmployeeRefSyncService employeeRefSyncService;

    private EmployeeEventPayload createPayload;
    private EmployeeRef existingRef;

    @BeforeEach
    void setUp() {
        createPayload = new EmployeeEventPayload(
                "EMP-1001", "John", "Doe", "ENGINEERING", "SENIOR_ENGINEER", "HYBRID",
                LocalDate.of(2024, 1, 15), "PAN123", "PF123", "UAN123",
                "1234567890", "SBI", "SBIN0001234"
        );

        existingRef = EmployeeRef.builder()
                .id(1L)
                .employeeId("EMP-1001")
                .firstName("John")
                .lastName("Doe")
                .department("ENGINEERING")
                .designation("SENIOR_ENGINEER")
                .workLocation("HYBRID")
                .joiningDate(LocalDate.of(2024, 1, 15))
                .panNumber("PAN123")
                .pfNumber("PF123")
                .pfUan("UAN123")
                .status(EmployeeRefStatus.ACTIVE)
                .bankAccountNumber("1234567890")
                .bankName("SBI")
                .ifscCode("SBIN0001234")
                .lastSyncedAt(LocalDateTime.now())
                .build();
    }

    @Test
    void handleEmployeeCreated_createsRef() {
        when(employeeRefRepository.existsByOrganizationIdAndEmployeeId(TenantTestSupport.TEST_ORG_ID, "EMP-1001")).thenReturn(false);
        when(employeeRefRepository.save(any(EmployeeRef.class))).thenAnswer(inv -> inv.getArgument(0));

        employeeRefSyncService.handleEmployeeCreated(TenantTestSupport.TEST_ORG_ID, createPayload);

        ArgumentCaptor<EmployeeRef> captor = ArgumentCaptor.forClass(EmployeeRef.class);
        verify(employeeRefRepository).save(captor.capture());
        EmployeeRef saved = captor.getValue();

        assertThat(saved.getEmployeeId()).isEqualTo("EMP-1001");
        assertThat(saved.getFirstName()).isEqualTo("John");
        assertThat(saved.getLastName()).isEqualTo("Doe");
        assertThat(saved.getStatus()).isEqualTo(EmployeeRefStatus.ACTIVE);
        assertThat(saved.getBankAccountNumber()).isEqualTo("1234567890");
        assertThat(saved.getDesignation()).isEqualTo("SENIOR_ENGINEER");
    }

    @Test
    void handleEmployeeCreated_alreadyExists_updates() {
        when(employeeRefRepository.existsByOrganizationIdAndEmployeeId(TenantTestSupport.TEST_ORG_ID, "EMP-1001")).thenReturn(true);
        when(employeeRefRepository.findByOrganizationIdAndEmployeeId(TenantTestSupport.TEST_ORG_ID, "EMP-1001"))
                .thenReturn(Optional.of(existingRef));
        when(employeeRefRepository.save(any(EmployeeRef.class))).thenAnswer(inv -> inv.getArgument(0));

        EmployeeEventPayload updatePayload = new EmployeeEventPayload(
                "EMP-1001", "Johnny", "Doe", "FINANCE", "LEAD", "REMOTE",
                LocalDate.of(2024, 1, 15), "PAN123", "PF123", "UAN123",
                "9876543210", "HDFC", "HDFC0001234"
        );

        employeeRefSyncService.handleEmployeeCreated(TenantTestSupport.TEST_ORG_ID, updatePayload);

        verify(employeeRefRepository).save(any(EmployeeRef.class));
        assertThat(existingRef.getFirstName()).isEqualTo("Johnny");
        assertThat(existingRef.getDepartment()).isEqualTo("FINANCE");
    }

    @Test
    void handleEmployeeUpdated_success() {
        when(employeeRefRepository.findByOrganizationIdAndEmployeeId(TenantTestSupport.TEST_ORG_ID, "EMP-1001"))
                .thenReturn(Optional.of(existingRef));
        when(employeeRefRepository.save(any(EmployeeRef.class))).thenAnswer(inv -> inv.getArgument(0));

        EmployeeEventPayload updatePayload = new EmployeeEventPayload(
                "EMP-1001", "Jane", null, "SALES", null, null,
                null, null, null, null, null, null, null
        );

        employeeRefSyncService.handleEmployeeUpdated(TenantTestSupport.TEST_ORG_ID, updatePayload);

        verify(employeeRefRepository).save(any(EmployeeRef.class));
        assertThat(existingRef.getFirstName()).isEqualTo("Jane");
        assertThat(existingRef.getDepartment()).isEqualTo("SALES");
        // Null fields should not have overwritten existing values
        assertThat(existingRef.getLastName()).isEqualTo("Doe");
    }

    @Test
    void handleEmployeeDeactivated_setsTerminated() {
        DeactivationEventPayload payload = new DeactivationEventPayload(
                "EMP-1001", LocalDate.of(2026, 8, 15)
        );
        when(employeeRefRepository.findByOrganizationIdAndEmployeeId(TenantTestSupport.TEST_ORG_ID, "EMP-1001"))
                .thenReturn(Optional.of(existingRef));
        when(employeeRefRepository.save(any(EmployeeRef.class))).thenAnswer(inv -> inv.getArgument(0));
        when(payrollPeriodRepository.findByOrganizationIdAndStatus(TenantTestSupport.TEST_ORG_ID, PayrollStatus.IN_PROGRESS))
                .thenReturn(List.of());
        when(payrollPeriodRepository.findByOrganizationIdAndStatus(TenantTestSupport.TEST_ORG_ID, PayrollStatus.CALCULATED))
                .thenReturn(List.of());

        employeeRefSyncService.handleEmployeeDeactivated(TenantTestSupport.TEST_ORG_ID, payload);

        assertThat(existingRef.getStatus()).isEqualTo(EmployeeRefStatus.TERMINATED);
        verify(employeeRefRepository).save(existingRef);
    }

    @Test
    void handleEmployeeDeactivated_proratesCurrentPayslip() {
        DeactivationEventPayload payload = new DeactivationEventPayload(
                "EMP-1001", LocalDate.of(2026, 8, 15)
        );

        PayrollPeriod inProgressPeriod = PayrollPeriod.builder()
                .id(1L)
                .periodMonth(8)
                .periodYear(2026)
                .startDate(LocalDate.of(2026, 8, 1))
                .endDate(LocalDate.of(2026, 8, 31))
                .status(PayrollStatus.IN_PROGRESS)
                .build();

        Payslip existingPayslip = Payslip.builder()
                .id(1L)
                .payrollPeriod(inProgressPeriod)
                .employeeRef(existingRef)
                .grossEarnings(BigDecimal.valueOf(70000))
                .totalDeductions(BigDecimal.valueOf(6000))
                .netPay(BigDecimal.valueOf(64000))
                .prorated(false)
                .locked(false)
                .lineItems(new ArrayList<>())
                .generatedAt(LocalDateTime.now())
                .build();

        when(employeeRefRepository.findByOrganizationIdAndEmployeeId(TenantTestSupport.TEST_ORG_ID, "EMP-1001"))
                .thenReturn(Optional.of(existingRef));
        when(employeeRefRepository.save(any(EmployeeRef.class))).thenAnswer(inv -> inv.getArgument(0));
        when(payrollPeriodRepository.findByOrganizationIdAndStatus(TenantTestSupport.TEST_ORG_ID, PayrollStatus.IN_PROGRESS))
                .thenReturn(List.of(inProgressPeriod));
        when(payrollPeriodRepository.findByOrganizationIdAndStatus(TenantTestSupport.TEST_ORG_ID, PayrollStatus.CALCULATED))
                .thenReturn(List.of());
        when(payslipRepository.findByPayrollPeriodAndEmployeeRef(inProgressPeriod, existingRef))
                .thenReturn(Optional.of(existingPayslip));
        when(payslipRepository.save(any(Payslip.class))).thenAnswer(inv -> inv.getArgument(0));

        employeeRefSyncService.handleEmployeeDeactivated(TenantTestSupport.TEST_ORG_ID, payload);

        assertThat(existingPayslip.isProrated()).isTrue();
        assertThat(existingPayslip.getProratedDays()).isEqualTo(15); // Aug 1-15
        assertThat(existingPayslip.getGrossEarnings()).isLessThan(BigDecimal.valueOf(70000));
        verify(payslipRepository).save(existingPayslip);
    }

    @Test
    void handleEmployeeDeactivated_locksPayslip() {
        DeactivationEventPayload payload = new DeactivationEventPayload(
                "EMP-1001", LocalDate.of(2026, 8, 15)
        );

        PayrollPeriod inProgressPeriod = PayrollPeriod.builder()
                .id(1L)
                .periodMonth(8)
                .periodYear(2026)
                .startDate(LocalDate.of(2026, 8, 1))
                .endDate(LocalDate.of(2026, 8, 31))
                .status(PayrollStatus.IN_PROGRESS)
                .build();

        Payslip existingPayslip = Payslip.builder()
                .id(1L)
                .payrollPeriod(inProgressPeriod)
                .employeeRef(existingRef)
                .grossEarnings(BigDecimal.valueOf(70000))
                .totalDeductions(BigDecimal.valueOf(6000))
                .netPay(BigDecimal.valueOf(64000))
                .prorated(false)
                .locked(false)
                .lineItems(new ArrayList<>())
                .generatedAt(LocalDateTime.now())
                .build();

        when(employeeRefRepository.findByOrganizationIdAndEmployeeId(TenantTestSupport.TEST_ORG_ID, "EMP-1001"))
                .thenReturn(Optional.of(existingRef));
        when(employeeRefRepository.save(any(EmployeeRef.class))).thenAnswer(inv -> inv.getArgument(0));
        when(payrollPeriodRepository.findByOrganizationIdAndStatus(TenantTestSupport.TEST_ORG_ID, PayrollStatus.IN_PROGRESS))
                .thenReturn(List.of(inProgressPeriod));
        when(payrollPeriodRepository.findByOrganizationIdAndStatus(TenantTestSupport.TEST_ORG_ID, PayrollStatus.CALCULATED))
                .thenReturn(List.of());
        when(payslipRepository.findByPayrollPeriodAndEmployeeRef(inProgressPeriod, existingRef))
                .thenReturn(Optional.of(existingPayslip));
        when(payslipRepository.save(any(Payslip.class))).thenAnswer(inv -> inv.getArgument(0));

        employeeRefSyncService.handleEmployeeDeactivated(TenantTestSupport.TEST_ORG_ID, payload);

        assertThat(existingPayslip.isLocked()).isTrue();
    }

    @Test
    void handleEmployeeDeactivated_notFound_throws() {
        DeactivationEventPayload payload = new DeactivationEventPayload(
                "EMP-9999", LocalDate.now()
        );
        when(employeeRefRepository.findByOrganizationIdAndEmployeeId(TenantTestSupport.TEST_ORG_ID, "EMP-9999"))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() -> employeeRefSyncService.handleEmployeeDeactivated(TenantTestSupport.TEST_ORG_ID, payload))
                .isInstanceOf(RuntimeException.class)
                .hasMessageContaining("EmployeeRef not found");
    }
}
