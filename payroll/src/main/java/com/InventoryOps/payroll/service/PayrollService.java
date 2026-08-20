package com.InventoryOps.payroll.service;

import com.InventoryOps.payroll.dto.*;

import java.util.List;

public interface PayrollService {
    PayrollPeriodResponse createPayrollPeriod(PayrollPeriodCreateRequest request);
    PayrollSummaryResponse calculatePayroll(Long periodId);
    PayrollPeriodResponse approvePayroll(Long periodId);
    PayrollPeriodResponse processPayroll(Long periodId);
    PayrollPeriodResponse getPayrollPeriod(Long periodId);
    PayslipResponse getPayslip(Long payslipId);
    List<PayslipResponse> getPayslipsByEmployee(String employeeId);

    // Individual employee-centric payroll generation and payslip rendering
    PayslipResponse generateEmployeePayroll(String employeeId, int month, int year, Integer effectiveWorkDays, Integer lopDays);
    String generatePayslipHtml(Long payslipId);
}
