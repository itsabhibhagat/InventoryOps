package com.InventoryOps.payroll.dto;

import com.InventoryOps.payroll.entity.Payslip;
import com.InventoryOps.payroll.entity.PayslipLineItem;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

public record PayslipResponse(
    Long id,
    String employeeId,
    String employeeName,
    String designation,
    String department,
    String workLocation,
    LocalDate joiningDate,
    String bankName,
    String bankAccountNumber,
    String panNumber,
    String pfNumber,
    String pfUan,
    int periodMonth,
    int periodYear,
    Integer totalWorkingDays,
    Integer effectiveWorkDays,
    Integer lopDays,
    BigDecimal masterGrossEarnings,
    BigDecimal grossEarnings,
    BigDecimal totalDeductions,
    BigDecimal netPay,
    String netPayInWords,
    boolean prorated,
    Integer proratedDays,
    boolean locked,
    LocalDateTime generatedAt,
    List<LineItemResponse> lineItems
) {
    public record LineItemResponse(
        String type,
        String name,
        BigDecimal masterAmount,
        BigDecimal amount
    ) {
        public static LineItemResponse from(PayslipLineItem item) {
            return new LineItemResponse(
                item.getType().name(),
                item.getName(),
                item.getMasterAmount(),
                item.getAmount()
            );
        }
    }

    public static PayslipResponse from(Payslip p) {
        String empName = p.getEmployeeName() != null ? p.getEmployeeName() :
                (p.getEmployeeRef() != null ? p.getEmployeeRef().getFirstName() + " " + p.getEmployeeRef().getLastName() : "");

        return new PayslipResponse(
            p.getId(),
            p.getEmployeeRef() != null ? p.getEmployeeRef().getEmployeeId() : null,
            empName,
            p.getDesignation() != null ? p.getDesignation() : (p.getEmployeeRef() != null ? p.getEmployeeRef().getDesignation() : null),
            p.getDepartment() != null ? p.getDepartment() : (p.getEmployeeRef() != null ? p.getEmployeeRef().getDepartment() : null),
            p.getWorkLocation() != null ? p.getWorkLocation() : (p.getEmployeeRef() != null ? p.getEmployeeRef().getWorkLocation() : null),
            p.getJoiningDate() != null ? p.getJoiningDate() : (p.getEmployeeRef() != null ? p.getEmployeeRef().getJoiningDate() : null),
            p.getBankName() != null ? p.getBankName() : (p.getEmployeeRef() != null ? p.getEmployeeRef().getBankName() : null),
            p.getBankAccountNumber() != null ? p.getBankAccountNumber() : (p.getEmployeeRef() != null ? p.getEmployeeRef().getBankAccountNumber() : null),
            p.getPanNumber() != null ? p.getPanNumber() : (p.getEmployeeRef() != null ? p.getEmployeeRef().getPanNumber() : null),
            p.getPfNumber() != null ? p.getPfNumber() : (p.getEmployeeRef() != null ? p.getEmployeeRef().getPfNumber() : null),
            p.getPfUan() != null ? p.getPfUan() : (p.getEmployeeRef() != null ? p.getEmployeeRef().getPfUan() : null),
            p.getPayrollPeriod() != null ? p.getPayrollPeriod().getPeriodMonth() : 0,
            p.getPayrollPeriod() != null ? p.getPayrollPeriod().getPeriodYear() : 0,
            p.getTotalWorkingDays(),
            p.getEffectiveWorkDays(),
            p.getLopDays(),
            p.getMasterGrossEarnings(),
            p.getGrossEarnings(),
            p.getTotalDeductions(),
            p.getNetPay(),
            p.getNetPayInWords(),
            p.isProrated(),
            p.getProratedDays(),
            p.isLocked(),
            p.getGeneratedAt(),
            p.getLineItems() != null ? p.getLineItems().stream().map(LineItemResponse::from).toList() : List.of()
        );
    }
}
