package com.InventoryOps.payroll.controller;

import com.InventoryOps.payroll.dto.*;
import com.InventoryOps.payroll.service.PayrollDisbursementService;
import com.InventoryOps.payroll.service.PayrollService;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(PayrollController.class)
@ActiveProfiles("test")
class PayrollControllerTest {

    @Autowired
    private MockMvc mockMvc;

    private ObjectMapper objectMapper;

    @MockitoBean
    private PayrollService payrollService;

    @MockitoBean
    private PayrollDisbursementService payrollDisbursementService;

    @BeforeEach
    void setUp() {
        objectMapper = new ObjectMapper().registerModule(new JavaTimeModule());
    }

    @Test
    void createPeriod_returns201() throws Exception {
        PayrollPeriodCreateRequest request = new PayrollPeriodCreateRequest(8, 2026);
        PayrollPeriodResponse response = new PayrollPeriodResponse(
                1L, 8, 2026, LocalDate.of(2026, 8, 1),
                LocalDate.of(2026, 8, 31), "DRAFT", null
        );
        when(payrollService.createPayrollPeriod(any())).thenReturn(response);

        mockMvc.perform(post("/api/v1/payroll/periods")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.periodMonth").value(8))
                .andExpect(jsonPath("$.periodYear").value(2026))
                .andExpect(jsonPath("$.status").value("DRAFT"));
    }

    @Test
    void generateEmployeePayroll_returns200() throws Exception {
        IndividualPayrollRequest request = new IndividualPayrollRequest(7, 2026, 31, 0);
        PayslipResponse response = new PayslipResponse(
                1L, "EMP-1001", "Alex Sharma", "Senior Software Engineer",
                "ENGINEERING", "Bangalore", LocalDate.of(2024, 3, 1),
                "National Bank", "987654321000", "ABCDE1234F", "KA/BLR/0012345/000/0007890", "100987654321",
                7, 2026, 31, 31, 0,
                BigDecimal.valueOf(50000), BigDecimal.valueOf(50000),
                BigDecimal.valueOf(6250), BigDecimal.valueOf(43750),
                "Rupees Forty Three Thousand Seven Hundred Fifty Only", false, 31, false, LocalDateTime.now(), List.of()
        );

        when(payrollService.generateEmployeePayroll(eq("EMP-1001"), eq(7), eq(2026), eq(31), eq(0)))
                .thenReturn(response);

        mockMvc.perform(post("/api/v1/payroll/employees/EMP-1001/generate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.employeeId").value("EMP-1001"))
                .andExpect(jsonPath("$.netPay").value(43750))
                .andExpect(jsonPath("$.netPayInWords").value("Rupees Forty Three Thousand Seven Hundred Fifty Only"));
    }

    @Test
    void getPayslipHtml_returns200() throws Exception {
        when(payrollService.generatePayslipHtml(1L))
                .thenReturn("<html><body>INVENTORYOPS PRIVATE LIMITED</body></html>");

        mockMvc.perform(get("/api/v1/payroll/employees/EMP-1001/payslips/1/html"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_HTML))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("INVENTORYOPS PRIVATE LIMITED")));
    }

    @Test
    void calculatePayroll_returns200() throws Exception {
        PayrollSummaryResponse summary = new PayrollSummaryResponse(
                1L, 8, 2026, "CALCULATED", 5,
                BigDecimal.valueOf(350000), BigDecimal.valueOf(42000), BigDecimal.valueOf(308000)
        );
        when(payrollService.calculatePayroll(1L)).thenReturn(summary);

        mockMvc.perform(post("/api/v1/payroll/periods/1/calculate"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalEmployees").value(5))
                .andExpect(jsonPath("$.status").value("CALCULATED"));
    }

    @Test
    void approvePayroll_returns200() throws Exception {
        PayrollPeriodResponse response = new PayrollPeriodResponse(
                1L, 8, 2026, LocalDate.of(2026, 8, 1),
                LocalDate.of(2026, 8, 31), "APPROVED", null
        );
        when(payrollService.approvePayroll(1L)).thenReturn(response);

        mockMvc.perform(post("/api/v1/payroll/periods/1/approve"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("APPROVED"));
    }

    @Test
    void processPayroll_returns200() throws Exception {
        PayrollPeriodResponse response = new PayrollPeriodResponse(
                1L, 8, 2026, LocalDate.of(2026, 8, 1),
                LocalDate.of(2026, 8, 31), "PROCESSED", LocalDateTime.now()
        );
        when(payrollService.processPayroll(1L)).thenReturn(response);

        mockMvc.perform(post("/api/v1/payroll/periods/1/process"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PROCESSED"));
    }

    @Test
    void getPayslip_returns200() throws Exception {
        PayslipResponse response = new PayslipResponse(
                1L, "EMP-1001", "John Doe", "Engineer", "IT", "HQ", LocalDate.now(),
                "SBI", "123", "PAN", "PF", "UAN", 8, 2026, 31, 31, 0,
                BigDecimal.valueOf(70000), BigDecimal.valueOf(70000), BigDecimal.valueOf(6000), BigDecimal.valueOf(64000),
                "Rupees Sixty Four Thousand Only", false, 31, false, LocalDateTime.now(), List.of()
        );
        when(payrollService.getPayslip(1L)).thenReturn(response);

        mockMvc.perform(get("/api/v1/payroll/payslips/1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.employeeId").value("EMP-1001"))
                .andExpect(jsonPath("$.netPay").value(64000));
    }

    @Test
    void getPayslipsByEmployee_returns200() throws Exception {
        PayslipResponse response = new PayslipResponse(
                1L, "EMP-1001", "John Doe", "Engineer", "IT", "HQ", LocalDate.now(),
                "SBI", "123", "PAN", "PF", "UAN", 8, 2026, 31, 31, 0,
                BigDecimal.valueOf(70000), BigDecimal.valueOf(70000), BigDecimal.valueOf(6000), BigDecimal.valueOf(64000),
                "Rupees Sixty Four Thousand Only", false, 31, false, LocalDateTime.now(), List.of()
        );
        when(payrollService.getPayslipsByEmployee("EMP-1001")).thenReturn(List.of(response));

        mockMvc.perform(get("/api/v1/payroll/payslips/employee/EMP-1001"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].employeeId").value("EMP-1001"));
    }
}
