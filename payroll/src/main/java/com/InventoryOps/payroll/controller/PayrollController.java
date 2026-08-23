package com.InventoryOps.payroll.controller;

import com.InventoryOps.payroll.dto.*;
import com.InventoryOps.payroll.service.PayrollDisbursementService;
import com.InventoryOps.payroll.service.PayrollService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/payroll")
@RequiredArgsConstructor
@Tag(name = "Payroll Execution", description = "Operations for payroll periods, individual employee payroll runs, approvals, and printable payslips")
public class PayrollController {

    private final PayrollService payrollService;
    private final PayrollDisbursementService payrollDisbursementService;

    // --- Individual Employee Payroll Endpoints ---

    @PostMapping("/employees/{employeeId}/generate")
    @Operation(summary = "Generate payroll for an individual employee", description = "Computes an itemized payslip for a specific employee for a given month/year, taking into account effective work days and LOP.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Employee payslip generated successfully"),
            @ApiResponse(responseCode = "404", description = "Employee or active salary structure not found"),
            @ApiResponse(responseCode = "422", description = "Employee terminated or payslip already locked")
    })
    public ResponseEntity<PayslipResponse> generateEmployeePayroll(
            @Parameter(description = "Employee ID, e.g. EMP-1001") @PathVariable String employeeId,
            @Valid @RequestBody IndividualPayrollRequest request) {
        return ResponseEntity.ok(payrollService.generateEmployeePayroll(
                employeeId, request.month(), request.year(), request.effectiveWorkDays(), request.lopDays()));
    }

    @GetMapping(value = "/employees/{employeeId}/payslips/{payslipId}/html", produces = MediaType.TEXT_HTML_VALUE)
    @Operation(summary = "Get printable HTML payslip matching company layout", description = "Renders a pixel-perfect, printable HTML payslip formatted exactly like the official company salary slip.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "HTML payslip rendered"),
            @ApiResponse(responseCode = "404", description = "Payslip not found")
    })
    public ResponseEntity<String> getPayslipHtml(
            @Parameter(description = "Employee ID") @PathVariable String employeeId,
            @Parameter(description = "Payslip ID") @PathVariable Long payslipId) {
        return ResponseEntity.ok(payrollService.generatePayslipHtml(payslipId));
    }

    @GetMapping("/employees/{employeeId}/payslips/{payslipId}")
    @Operation(summary = "Get employee payslip details", description = "Retrieves an individual payslip with line items and snapshot attributes.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Payslip retrieved"),
            @ApiResponse(responseCode = "404", description = "Payslip not found")
    })
    public ResponseEntity<PayslipResponse> getEmployeePayslip(
            @Parameter(description = "Employee ID") @PathVariable String employeeId,
            @Parameter(description = "Payslip ID") @PathVariable Long payslipId) {
        return ResponseEntity.ok(payrollService.getPayslip(payslipId));
    }

    @GetMapping("/employees/{employeeId}/payslips")
    @Operation(summary = "Get all payslips for an employee", description = "Retrieves historical payslips for a given employee.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "List of employee payslips"),
            @ApiResponse(responseCode = "404", description = "Employee not found")
    })
    public ResponseEntity<List<PayslipResponse>> getEmployeePayslips(
            @Parameter(description = "Employee ID, e.g. EMP-1001") @PathVariable String employeeId) {
        return ResponseEntity.ok(payrollService.getPayslipsByEmployee(employeeId));
    }

    // --- Disbursement Endpoints ---

    @PostMapping("/periods/{id}/disburse")
    @Operation(summary = "Disburse salaries for a processed payroll period",
            description = "Sends every unpaid payslip in the period to Payment Service as one salary "
                    + "batch, paying each employee directly into their bank account. Idempotent: "
                    + "re-running returns the existing batch rather than paying twice, and payslips "
                    + "already PAID are skipped. Payslips move to INITIATED here and only to PAID "
                    + "when the bank confirms via payment.events.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Disbursement submitted (see per-payslip results)"),
            @ApiResponse(responseCode = "403", description = "Payroll service disabled for this organization"),
            @ApiResponse(responseCode = "404", description = "Payroll period not found"),
            @ApiResponse(responseCode = "422", description = "Period is not PROCESSED yet")
    })
    public ResponseEntity<DisbursementResponse> disburse(
            @Parameter(description = "Payroll period ID") @PathVariable Long id) {
        return ResponseEntity.ok(payrollDisbursementService.disburse(id));
    }

    @GetMapping("/periods/{id}/payment-status")
    @Operation(summary = "Payment status of every payslip in a period",
            description = "Shows who has actually been paid, who is still in flight, and who failed "
                    + "with a reason — the view Finance needs after a salary run.")
    public ResponseEntity<DisbursementResponse> getDisbursementStatus(
            @Parameter(description = "Payroll period ID") @PathVariable Long id) {
        return ResponseEntity.ok(payrollDisbursementService.getDisbursementStatus(id));
    }

    // --- Period Batch Run Endpoints ---

    @PostMapping("/periods")
    @Operation(summary = "Create payroll period", description = "Initializes a draft monthly payroll period.")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Payroll period created"),
            @ApiResponse(responseCode = "422", description = "Payroll period for given month/year already exists")
    })
    public ResponseEntity<PayrollPeriodResponse> createPeriod(
            @Valid @RequestBody PayrollPeriodCreateRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(payrollService.createPayrollPeriod(request));
    }

    @PostMapping("/periods/{id}/calculate")
    @Operation(summary = "Calculate payroll for period (batch)", description = "Computes earnings, deductions, and net pay for all active employees with active salary structures.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Payroll calculated"),
            @ApiResponse(responseCode = "404", description = "Period not found"),
            @ApiResponse(responseCode = "422", description = "Invalid status transition for calculation")
    })
    public ResponseEntity<PayrollSummaryResponse> calculatePayroll(
            @Parameter(description = "Payroll period ID") @PathVariable Long id) {
        return ResponseEntity.ok(payrollService.calculatePayroll(id));
    }

    @PostMapping("/periods/{id}/approve")
    @Operation(summary = "Approve payroll period", description = "Transitions a CALCULATED payroll period to APPROVED status.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Period approved"),
            @ApiResponse(responseCode = "422", description = "Period must be CALCULATED before approval")
    })
    public ResponseEntity<PayrollPeriodResponse> approvePayroll(
            @Parameter(description = "Payroll period ID") @PathVariable Long id) {
        return ResponseEntity.ok(payrollService.approvePayroll(id));
    }

    @PostMapping("/periods/{id}/process")
    @Operation(summary = "Process and finalize payroll period", description = "Transitions APPROVED period to PROCESSED, locks all payslips as immutable records.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Period processed and locked"),
            @ApiResponse(responseCode = "422", description = "Period must be APPROVED before processing")
    })
    public ResponseEntity<PayrollPeriodResponse> processPayroll(
            @Parameter(description = "Payroll period ID") @PathVariable Long id) {
        return ResponseEntity.ok(payrollService.processPayroll(id));
    }

    @GetMapping("/periods/{id}")
    @Operation(summary = "Get payroll period details", description = "Retrieves period status, start/end dates, and processed timestamp.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Period retrieved"),
            @ApiResponse(responseCode = "404", description = "Period not found")
    })
    public ResponseEntity<PayrollPeriodResponse> getPayrollPeriod(
            @Parameter(description = "Payroll period ID") @PathVariable Long id) {
        return ResponseEntity.ok(payrollService.getPayrollPeriod(id));
    }

    @GetMapping("/payslips/{id}")
    @Operation(summary = "Get payslip by ID", description = "Retrieves an itemized payslip with all line item earnings and deductions.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Payslip retrieved"),
            @ApiResponse(responseCode = "404", description = "Payslip not found")
    })
    public ResponseEntity<PayslipResponse> getPayslip(
            @Parameter(description = "Payslip ID") @PathVariable Long id) {
        return ResponseEntity.ok(payrollService.getPayslip(id));
    }

    @GetMapping("/payslips/employee/{employeeId}")
    @Operation(summary = "Get payslips for employee", description = "Retrieves historical payslips for a given employee.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "List of employee payslips"),
            @ApiResponse(responseCode = "404", description = "Employee not found in payroll ref")
    })
    public ResponseEntity<List<PayslipResponse>> getPayslipsByEmployee(
            @Parameter(description = "Employee ID, e.g. EMP-1001") @PathVariable String employeeId) {
        return ResponseEntity.ok(payrollService.getPayslipsByEmployee(employeeId));
    }
}
