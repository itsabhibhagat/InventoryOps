package com.InventoryOps.payroll.service;

import com.InventoryOps.payroll.dto.PayrollPeriodCreateRequest;
import com.InventoryOps.payroll.dto.PayrollPeriodResponse;
import com.InventoryOps.payroll.dto.PayrollSummaryResponse;
import com.InventoryOps.payroll.dto.PayslipResponse;
import com.InventoryOps.payroll.entity.*;
import com.InventoryOps.payroll.enums.*;
import com.InventoryOps.payroll.exception.PayrollProcessingException;
import com.InventoryOps.payroll.exception.ResourceNotFoundException;
import com.InventoryOps.payroll.event.OutboxWriter;
import com.InventoryOps.payroll.repository.*;
import com.InventoryOps.payroll.tenant.TenantTestSupport;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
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
class PayrollServiceTest {

    @Mock
    private PayrollPeriodRepository payrollPeriodRepository;

    @Mock
    private PayslipRepository payslipRepository;

    @Mock
    private EmployeeRefRepository employeeRefRepository;

    @Mock
    private SalaryStructureRepository salaryStructureRepository;

    @Mock
    private EmployeeServiceClient employeeServiceClient;

    @Mock
    private OutboxWriter outboxWriter;

    @InjectMocks
    private PayrollServiceImpl payrollService;

    private EmployeeRef activeEmployee;
    private SalaryStructure salaryStructure;
    private PayrollPeriod draftPeriod;

    @AfterEach
    void tearDown() {
        TenantTestSupport.clear();
    }

    @BeforeEach
    void setUp() {
        // PayrollServiceImpl now reads the organization from the request-scoped tenant context
        // (Section 4) instead of querying globally, so tests must bind one.
        TenantTestSupport.bind();
        activeEmployee = EmployeeRef.builder()
                .id(1L)
                .employeeId("EMP-1001")
                .firstName("Alex")
                .lastName("Sharma")
                .department("ENGINEERING")
                .designation("Senior Software Engineer")
                .workLocation("Bangalore")
                .joiningDate(LocalDate.of(2024, 3, 1))
                .status(EmployeeRefStatus.ACTIVE)
                .panNumber("ABCDE1234F")
                .pfNumber("KA/BLR/0012345/000/0007890")
                .pfUan("100987654321")
                .bankAccountNumber("987654321000")
                .bankName("National Bank")
                .ifscCode("NATB0001234")
                .lastSyncedAt(LocalDateTime.now())
                .build();

        SalaryComponent pfComponent = SalaryComponent.builder()
                .id(1L)
                .componentType(ComponentType.DEDUCTION)
                .componentName("PF")
                .calculationType(CalculationType.FIXED_AMOUNT)
                .value(BigDecimal.valueOf(6000))
                .build();

        SalaryComponent ptComponent = SalaryComponent.builder()
                .id(2L)
                .componentType(ComponentType.DEDUCTION)
                .componentName("PROF TAX")
                .calculationType(CalculationType.FIXED_AMOUNT)
                .value(BigDecimal.valueOf(200))
                .build();

        SalaryComponent lwfComponent = SalaryComponent.builder()
                .id(3L)
                .componentType(ComponentType.DEDUCTION)
                .componentName("LABOUR WELFARE FUND")
                .calculationType(CalculationType.FIXED_AMOUNT)
                .value(BigDecimal.valueOf(50))
                .build();

        salaryStructure = SalaryStructure.builder()
                .id(1L)
                .employeeRef(activeEmployee)
                .basicSalary(BigDecimal.valueOf(50000))
                .effectiveFrom(LocalDate.of(2024, 3, 1))
                .active(true)
                .components(new ArrayList<>(List.of(pfComponent, ptComponent, lwfComponent)))
                .createdAt(LocalDateTime.now())
                .updatedAt(LocalDateTime.now())
                .build();

        draftPeriod = PayrollPeriod.builder()
                .id(1L)
                .periodMonth(7)
                .periodYear(2026)
                .startDate(LocalDate.of(2026, 7, 1))
                .endDate(LocalDate.of(2026, 7, 31))
                .status(PayrollStatus.DRAFT)
                .build();
    }

    @Test
    void createPayrollPeriod_success() {
        PayrollPeriodCreateRequest request = new PayrollPeriodCreateRequest(8, 2026);
        when(payrollPeriodRepository.findByOrganizationIdAndPeriodMonthAndPeriodYear(TenantTestSupport.TEST_ORG_ID, 8, 2026))
                .thenReturn(Optional.empty());
        when(payrollPeriodRepository.save(any(PayrollPeriod.class))).thenReturn(draftPeriod);

        PayrollPeriodResponse response = payrollService.createPayrollPeriod(request);

        assertThat(response).isNotNull();
        verify(payrollPeriodRepository).save(any(PayrollPeriod.class));
    }

    @Test
    void createPayrollPeriod_duplicate_throws() {
        PayrollPeriodCreateRequest request = new PayrollPeriodCreateRequest(7, 2026);
        when(payrollPeriodRepository.findByOrganizationIdAndPeriodMonthAndPeriodYear(TenantTestSupport.TEST_ORG_ID, 7, 2026))
                .thenReturn(Optional.of(draftPeriod));

        assertThatThrownBy(() -> payrollService.createPayrollPeriod(request))
                .isInstanceOf(PayrollProcessingException.class)
                .hasMessageContaining("already exists");
    }

    @Test
    void generateEmployeePayroll_matchesReferenceStructure() {
        when(payrollPeriodRepository.findByOrganizationIdAndPeriodMonthAndPeriodYear(TenantTestSupport.TEST_ORG_ID, 7, 2026))
                .thenReturn(Optional.of(draftPeriod));
        when(employeeRefRepository.findByOrganizationIdAndEmployeeId(TenantTestSupport.TEST_ORG_ID, "EMP-1001"))
                .thenReturn(Optional.of(activeEmployee));
        when(salaryStructureRepository.findByEmployeeRefAndActiveTrue(activeEmployee))
                .thenReturn(Optional.of(salaryStructure));
        when(payslipRepository.findByPayrollPeriodAndEmployeeRef(draftPeriod, activeEmployee))
                .thenReturn(Optional.empty());
        when(payslipRepository.save(any(Payslip.class))).thenAnswer(inv -> {
            Payslip p = inv.getArgument(0);
            p.setId(10L);
            return p;
        });

        PayslipResponse response = payrollService.generateEmployeePayroll("EMP-1001", 7, 2026, 31, 0);

        assertThat(response).isNotNull();
        assertThat(response.employeeId()).isEqualTo("EMP-1001");
        assertThat(response.employeeName()).isEqualTo("Alex Sharma");
        assertThat(response.designation()).isEqualTo("Senior Software Engineer");
        assertThat(response.grossEarnings()).isEqualByComparingTo(BigDecimal.valueOf(50000));
        assertThat(response.totalDeductions()).isEqualByComparingTo(BigDecimal.valueOf(6250));
        assertThat(response.netPay()).isEqualByComparingTo(BigDecimal.valueOf(43750));
        assertThat(response.effectiveWorkDays()).isEqualTo(31);
        assertThat(response.lopDays()).isEqualTo(0);
        assertThat(response.netPayInWords()).isEqualTo("Rupees Forty Three Thousand Seven Hundred Fifty Only");
    }

    @Test
    void calculatePayroll_success() {
        when(payrollPeriodRepository.findByOrganizationIdAndId(TenantTestSupport.TEST_ORG_ID, 1L)).thenReturn(Optional.of(draftPeriod));
        when(payrollPeriodRepository.save(any(PayrollPeriod.class))).thenReturn(draftPeriod);
        when(employeeRefRepository.findByOrganizationIdAndStatus(TenantTestSupport.TEST_ORG_ID, EmployeeRefStatus.ACTIVE))
                .thenReturn(List.of(activeEmployee));
        when(payslipRepository.findByPayrollPeriodAndEmployeeRef(any(), any()))
                .thenReturn(Optional.empty());
        when(salaryStructureRepository.findByEmployeeRefAndActiveTrue(activeEmployee))
                .thenReturn(Optional.of(salaryStructure));
        when(payslipRepository.save(any(Payslip.class))).thenAnswer(inv -> inv.getArgument(0));

        PayrollSummaryResponse summary = payrollService.calculatePayroll(1L);

        assertThat(summary).isNotNull();
        assertThat(summary.totalEmployees()).isEqualTo(1);
        assertThat(summary.totalGrossEarnings()).isGreaterThan(BigDecimal.ZERO);
        assertThat(summary.totalNetPay()).isGreaterThan(BigDecimal.ZERO);
        verify(payslipRepository).save(any(Payslip.class));
    }

    @Test
    void calculatePayroll_skipsEmployeeWithoutStructure() {
        when(payrollPeriodRepository.findByOrganizationIdAndId(TenantTestSupport.TEST_ORG_ID, 1L)).thenReturn(Optional.of(draftPeriod));
        when(payrollPeriodRepository.save(any(PayrollPeriod.class))).thenReturn(draftPeriod);
        when(employeeRefRepository.findByOrganizationIdAndStatus(TenantTestSupport.TEST_ORG_ID, EmployeeRefStatus.ACTIVE))
                .thenReturn(List.of(activeEmployee));
        when(payslipRepository.findByPayrollPeriodAndEmployeeRef(any(), any()))
                .thenReturn(Optional.empty());
        when(salaryStructureRepository.findByEmployeeRefAndActiveTrue(activeEmployee))
                .thenReturn(Optional.empty());

        PayrollSummaryResponse summary = payrollService.calculatePayroll(1L);

        assertThat(summary.totalEmployees()).isEqualTo(0);
        verify(payslipRepository, never()).save(any(Payslip.class));
    }

    @Test
    void calculatePayroll_wrongStatus_throws() {
        draftPeriod.setStatus(PayrollStatus.PROCESSED);
        when(payrollPeriodRepository.findByOrganizationIdAndId(TenantTestSupport.TEST_ORG_ID, 1L)).thenReturn(Optional.of(draftPeriod));

        assertThatThrownBy(() -> payrollService.calculatePayroll(1L))
                .isInstanceOf(PayrollProcessingException.class)
                .hasMessageContaining("Cannot calculate");
    }

    @Test
    void approvePayroll_success() {
        draftPeriod.setStatus(PayrollStatus.CALCULATED);
        when(payrollPeriodRepository.findByOrganizationIdAndId(TenantTestSupport.TEST_ORG_ID, 1L)).thenReturn(Optional.of(draftPeriod));
        when(payrollPeriodRepository.save(any(PayrollPeriod.class))).thenAnswer(inv -> inv.getArgument(0));

        PayrollPeriodResponse response = payrollService.approvePayroll(1L);

        assertThat(response.status()).isEqualTo("APPROVED");
    }

    @Test
    void approvePayroll_notCalculated_throws() {
        draftPeriod.setStatus(PayrollStatus.DRAFT);
        when(payrollPeriodRepository.findByOrganizationIdAndId(TenantTestSupport.TEST_ORG_ID, 1L)).thenReturn(Optional.of(draftPeriod));

        assertThatThrownBy(() -> payrollService.approvePayroll(1L))
                .isInstanceOf(PayrollProcessingException.class)
                .hasMessageContaining("Can only approve CALCULATED");
    }

    @Test
    void processPayroll_success() {
        draftPeriod.setStatus(PayrollStatus.APPROVED);
        when(payrollPeriodRepository.findByOrganizationIdAndId(TenantTestSupport.TEST_ORG_ID, 1L)).thenReturn(Optional.of(draftPeriod));
        when(payrollPeriodRepository.save(any(PayrollPeriod.class))).thenAnswer(inv -> inv.getArgument(0));
        when(payslipRepository.findByPayrollPeriod(draftPeriod)).thenReturn(List.of());
        when(payslipRepository.saveAll(any())).thenReturn(List.of());

        PayrollPeriodResponse response = payrollService.processPayroll(1L);

        assertThat(response.status()).isEqualTo("PROCESSED");
        assertThat(response.processedAt()).isNotNull();
    }

    @Test
    void processPayroll_notApproved_throws() {
        draftPeriod.setStatus(PayrollStatus.CALCULATED);
        when(payrollPeriodRepository.findByOrganizationIdAndId(TenantTestSupport.TEST_ORG_ID, 1L)).thenReturn(Optional.of(draftPeriod));

        assertThatThrownBy(() -> payrollService.processPayroll(1L))
                .isInstanceOf(PayrollProcessingException.class)
                .hasMessageContaining("Can only process APPROVED");
    }

    @Test
    void getPayslip_success() {
        Payslip payslip = Payslip.builder()
                .id(1L)
                .payrollPeriod(draftPeriod)
                .employeeRef(activeEmployee)
                .grossEarnings(BigDecimal.valueOf(50000))
                .totalDeductions(BigDecimal.valueOf(6250))
                .netPay(BigDecimal.valueOf(43750))
                .prorated(false)
                .locked(false)
                .lineItems(new ArrayList<>())
                .generatedAt(LocalDateTime.now())
                .build();
        when(payslipRepository.findByOrganizationIdAndId(TenantTestSupport.TEST_ORG_ID, 1L)).thenReturn(Optional.of(payslip));

        PayslipResponse response = payrollService.getPayslip(1L);

        assertThat(response).isNotNull();
        assertThat(response.employeeId()).isEqualTo("EMP-1001");
        assertThat(response.netPay()).isEqualTo(BigDecimal.valueOf(43750));
    }

    @Test
    void generatePayslipHtml_success() {
        PayslipLineItem basicItem = PayslipLineItem.builder()
                .type(ComponentType.EARNING)
                .name("BASIC")
                .masterAmount(BigDecimal.valueOf(50000))
                .amount(BigDecimal.valueOf(50000))
                .build();

        Payslip payslip = Payslip.builder()
                .id(1L)
                .payrollPeriod(draftPeriod)
                .employeeRef(activeEmployee)
                .employeeName("Alex Sharma")
                .designation("Senior Software Engineer")
                .department("ENGINEERING")
                .workLocation("Bangalore")
                .joiningDate(LocalDate.of(2024, 3, 1))
                .panNumber("ABCDE1234F")
                .pfNumber("KA/BLR/0012345/000/0007890")
                .pfUan("100987654321")
                .bankAccountNumber("987654321000")
                .bankName("National Bank")
                .effectiveWorkDays(31)
                .lopDays(0)
                .masterGrossEarnings(BigDecimal.valueOf(50000))
                .grossEarnings(BigDecimal.valueOf(50000))
                .totalDeductions(BigDecimal.valueOf(6250))
                .netPay(BigDecimal.valueOf(43750))
                .netPayInWords("Rupees Forty Three Thousand Seven Hundred Fifty Only")
                .lineItems(new ArrayList<>(List.of(basicItem)))
                .build();

        when(payslipRepository.findByOrganizationIdAndId(TenantTestSupport.TEST_ORG_ID, 1L)).thenReturn(Optional.of(payslip));

        String html = payrollService.generatePayslipHtml(1L);

        assertThat(html).contains("INVENTORYOPS PRIVATE LIMITED");
        assertThat(html).contains("Alex Sharma");
        assertThat(html).contains("43750");
        assertThat(html).contains("Rupees Forty Three Thousand Seven Hundred Fifty Only");
    }

    @Test
    void getPayslipsByEmployee_success() {
        Payslip payslip = Payslip.builder()
                .id(1L)
                .payrollPeriod(draftPeriod)
                .employeeRef(activeEmployee)
                .grossEarnings(BigDecimal.valueOf(50000))
                .totalDeductions(BigDecimal.valueOf(6250))
                .netPay(BigDecimal.valueOf(43750))
                .prorated(false)
                .locked(false)
                .lineItems(new ArrayList<>())
                .generatedAt(LocalDateTime.now())
                .build();
        when(employeeRefRepository.findByOrganizationIdAndEmployeeId(TenantTestSupport.TEST_ORG_ID, "EMP-1001"))
                .thenReturn(Optional.of(activeEmployee));
        when(payslipRepository.findByEmployeeRef(activeEmployee))
                .thenReturn(List.of(payslip));

        List<PayslipResponse> responses = payrollService.getPayslipsByEmployee("EMP-1001");

        assertThat(responses).hasSize(1);
        assertThat(responses.get(0).employeeId()).isEqualTo("EMP-1001");
    }

    @Test
    void getPayrollPeriod_notFound_throws() {
        when(payrollPeriodRepository.findByOrganizationIdAndId(TenantTestSupport.TEST_ORG_ID, 999L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> payrollService.getPayrollPeriod(999L))
                .isInstanceOf(ResourceNotFoundException.class);
    }
}
