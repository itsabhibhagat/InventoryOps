package com.InventoryOps.payroll.service;

import com.InventoryOps.payroll.dto.DisbursementResponse;
import com.InventoryOps.payroll.dto.PaymentDtos;
import com.InventoryOps.payroll.entity.EmployeeRef;
import com.InventoryOps.payroll.entity.PayrollPeriod;
import com.InventoryOps.payroll.entity.Payslip;
import com.InventoryOps.payroll.enums.PayrollStatus;
import com.InventoryOps.payroll.enums.PayslipPaymentStatus;
import com.InventoryOps.payroll.event.OutboxWriter;
import com.InventoryOps.payroll.exception.PayrollProcessingException;
import com.InventoryOps.payroll.exception.ResourceNotFoundException;
import com.InventoryOps.payroll.repository.PayrollPeriodRepository;
import com.InventoryOps.payroll.repository.PayslipRepository;
import com.InventoryOps.payroll.tenant.TenantTestSupport;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class PayrollDisbursementServiceTest {

    @BeforeEach
    void setUp() {
        TenantTestSupport.bind();
    }

    @AfterEach
    void tearDown() {
        TenantTestSupport.clear();
    }

    @Mock
    private PayrollPeriodRepository payrollPeriodRepository;

    @Mock
    private PayslipRepository payslipRepository;

    @Mock
    private PaymentServiceClient paymentServiceClient;

    @Mock
    private OutboxWriter outboxWriter;

    @InjectMocks
    private PayrollDisbursementService disbursementService;

    @Test
    void disburse_periodNotFound_throwsException() {
        when(payrollPeriodRepository.findByOrganizationIdAndId(TenantTestSupport.TEST_ORG_ID, 1L))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() -> disbursementService.disburse(1L))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void disburse_periodNotProcessed_throwsException() {
        PayrollPeriod period = PayrollPeriod.builder()
                .id(1L)
                .organizationId(TenantTestSupport.TEST_ORG_ID)
                .status(PayrollStatus.DRAFT)
                .build();
        when(payrollPeriodRepository.findByOrganizationIdAndId(TenantTestSupport.TEST_ORG_ID, 1L))
                .thenReturn(Optional.of(period));

        assertThatThrownBy(() -> disbursementService.disburse(1L))
                .isInstanceOf(PayrollProcessingException.class)
                .hasMessageContaining("must be PROCESSED before it can be disbursed");
    }

    @Test
    void disburse_success() {
        PayrollPeriod period = PayrollPeriod.builder()
                .id(1L)
                .organizationId(TenantTestSupport.TEST_ORG_ID)
                .periodMonth(8)
                .periodYear(2026)
                .status(PayrollStatus.PROCESSED)
                .build();

        EmployeeRef emp = EmployeeRef.builder()
                .id(101L)
                .organizationId(TenantTestSupport.TEST_ORG_ID)
                .employeeId("EMP-1001")
                .bankAccountNumber("12345678")
                .ifscCode("SBIN0001234")
                .bankName("SBI")
                .build();

        Payslip payslip = Payslip.builder()
                .id(201L)
                .employeeRef(emp)
                .employeeName("Test User")
                .netPay(BigDecimal.valueOf(50000))
                .paymentStatus(PayslipPaymentStatus.NOT_STARTED)
                .build();

        when(payrollPeriodRepository.findByOrganizationIdAndId(TenantTestSupport.TEST_ORG_ID, 1L))
                .thenReturn(Optional.of(period));
        when(payslipRepository.findByPayrollPeriod(period))
                .thenReturn(List.of(payslip));

        PaymentDtos.ItemResult itemResult = new PaymentDtos.ItemResult("201", "EMP-1001", "PI-999", "COMPLETED", BigDecimal.valueOf(50000), null);
        PaymentDtos.BatchResponse batchResponse = new PaymentDtos.BatchResponse("BATCH-1", "payroll-period-1", "COMPLETED", 1, 1, 0, BigDecimal.valueOf(50000), "INR", List.of(itemResult));
        when(paymentServiceClient.createBatchPayout(any())).thenReturn(batchResponse);
        when(payslipRepository.findById(201L)).thenReturn(Optional.of(payslip));

        DisbursementResponse response = disbursementService.disburse(1L);

        assertThat(response).isNotNull();
        assertThat(response.payoutBatchId()).isEqualTo("BATCH-1");
        verify(outboxWriter).append(any(), any(), any(), any(), any());
    }
}
