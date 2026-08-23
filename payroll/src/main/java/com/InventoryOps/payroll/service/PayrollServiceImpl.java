package com.InventoryOps.payroll.service;

import com.InventoryOps.payroll.dto.*;
import com.InventoryOps.payroll.entity.*;
import com.InventoryOps.payroll.enums.*;
import com.InventoryOps.payroll.exception.*;
import com.InventoryOps.payroll.repository.*;
import com.InventoryOps.payroll.event.OutboxWriter;
import com.InventoryOps.payroll.security.RequirePermission;
import com.InventoryOps.payroll.tenant.TenantContext;
import com.InventoryOps.payroll.util.NumberToWordsUtil;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.HashMap;
import java.util.Locale;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
@Transactional(readOnly = true)
public class PayrollServiceImpl implements PayrollService {

    private final PayrollPeriodRepository payrollPeriodRepository;
    private final PayslipRepository payslipRepository;
    private final EmployeeRefRepository employeeRefRepository;
    private final SalaryStructureRepository salaryStructureRepository;
    private final EmployeeServiceClient employeeServiceClient;
    private final OutboxWriter outboxWriter;

    @Override
    @Transactional
    @RequirePermission("payroll.calculate")
    public PayrollPeriodResponse createPayrollPeriod(PayrollPeriodCreateRequest request) {
        UUID organizationId = TenantContext.getOrganizationId();
        payrollPeriodRepository
                .findByOrganizationIdAndPeriodMonthAndPeriodYear(organizationId, request.month(), request.year())
                .ifPresent(existing -> {
                    throw new PayrollProcessingException(
                            "Payroll period already exists for " + request.month() + "/" + request.year());
                });

        YearMonth ym = YearMonth.of(request.year(), request.month());
        PayrollPeriod period = PayrollPeriod.builder()
                .organizationId(organizationId)
                .periodMonth(request.month())
                .periodYear(request.year())
                .startDate(ym.atDay(1))
                .endDate(ym.atEndOfMonth())
                .status(PayrollStatus.DRAFT)
                .build();

        PayrollPeriod saved = payrollPeriodRepository.save(period);
        log.info("Created payroll period: {}/{}", request.month(), request.year());
        return PayrollPeriodResponse.from(saved);
    }

    @Override
    @Transactional
    @RequirePermission("payroll.calculate")
    public PayslipResponse generateEmployeePayroll(
            String employeeId, int month, int year, Integer effectiveWorkDays, Integer lopDays) {

        UUID organizationId = TenantContext.getOrganizationId();

        // 1. Get or create payroll period
        PayrollPeriod period = payrollPeriodRepository
                .findByOrganizationIdAndPeriodMonthAndPeriodYear(organizationId, month, year)
                .orElseGet(() -> {
                    YearMonth ym = YearMonth.of(year, month);
                    PayrollPeriod newPeriod = PayrollPeriod.builder()
                            .organizationId(organizationId)
                            .periodMonth(month)
                            .periodYear(year)
                            .startDate(ym.atDay(1))
                            .endDate(ym.atEndOfMonth())
                            .status(PayrollStatus.DRAFT)
                            .build();
                    return payrollPeriodRepository.save(newPeriod);
                });

        // 2. Get EmployeeRef (sync from Employee service if missing locally)
        EmployeeRef empRef = employeeRefRepository
                .findByOrganizationIdAndEmployeeId(organizationId, employeeId)
                .orElseGet(() -> syncEmployeeFromService(organizationId, employeeId));

        if (empRef.getStatus() == EmployeeRefStatus.TERMINATED) {
            throw new PayrollProcessingException("Cannot generate payroll for terminated employee: " + employeeId);
        }

        // 3. Get Active Salary Structure
        SalaryStructure structure = salaryStructureRepository.findByEmployeeRefAndActiveTrue(empRef)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "No active salary structure found for employee: " + employeeId));

        // 4. Check for existing payslip in this period
        Payslip payslip = payslipRepository.findByPayrollPeriodAndEmployeeRef(period, empRef)
                .orElseGet(() -> Payslip.builder()
                        .organizationId(organizationId)
                        .payrollPeriod(period)
                        .employeeRef(empRef)
                        .build());

        if (payslip.isLocked()) {
            throw new PayrollProcessingException("Cannot regenerate a locked payslip for " + employeeId);
        }

        // 5. Calculate and populate snapshot
        populatePayslip(payslip, empRef, structure, period, effectiveWorkDays, lopDays);

        Payslip saved = payslipRepository.save(payslip);
        log.info("Generated payroll for employee: {} in period {}/{}", employeeId, month, year);

        return PayslipResponse.from(saved);
    }

    @Override
    @Transactional
    @RequirePermission("payroll.calculate")
    public PayrollSummaryResponse calculatePayroll(Long periodId) {
        UUID organizationId = TenantContext.getOrganizationId();
        PayrollPeriod period = payrollPeriodRepository.findByOrganizationIdAndId(organizationId, periodId)
                .orElseThrow(() -> new ResourceNotFoundException("Payroll period not found: " + periodId));

        if (period.getStatus() != PayrollStatus.DRAFT && period.getStatus() != PayrollStatus.IN_PROGRESS) {
            throw new PayrollProcessingException(
                    "Cannot calculate payroll for period with status: " + period.getStatus());
        }

        period.setStatus(PayrollStatus.IN_PROGRESS);
        payrollPeriodRepository.save(period);

        // Get all ACTIVE employees
        List<EmployeeRef> activeEmployees =
                employeeRefRepository.findByOrganizationIdAndStatus(organizationId, EmployeeRefStatus.ACTIVE);

        BigDecimal totalGross = BigDecimal.ZERO;
        BigDecimal totalDeductions = BigDecimal.ZERO;
        BigDecimal totalNet = BigDecimal.ZERO;
        int processedCount = 0;

        for (EmployeeRef empRef : activeEmployees) {
            // Skip if locked payslip already exists
            var existingOpt = payslipRepository.findByPayrollPeriodAndEmployeeRef(period, empRef);
            if (existingOpt.isPresent() && existingOpt.get().isLocked()) {
                log.info("Payslip already locked for {} in period {}/{}, skipping",
                        empRef.getEmployeeId(), period.getPeriodMonth(), period.getPeriodYear());
                continue;
            }

            // Get active salary structure
            var structureOpt = salaryStructureRepository.findByEmployeeRefAndActiveTrue(empRef);
            if (structureOpt.isEmpty()) {
                log.warn("No active salary structure for {}, skipping", empRef.getEmployeeId());
                continue;
            }

            SalaryStructure structure = structureOpt.get();
            Payslip payslip = existingOpt.orElseGet(() -> Payslip.builder()
                    .organizationId(organizationId)
                    .payrollPeriod(period)
                    .employeeRef(empRef)
                    .build());

            populatePayslip(payslip, empRef, structure, period, null, null);
            payslipRepository.save(payslip);

            totalGross = totalGross.add(payslip.getGrossEarnings());
            totalDeductions = totalDeductions.add(payslip.getTotalDeductions());
            totalNet = totalNet.add(payslip.getNetPay());
            processedCount++;
        }

        period.setStatus(PayrollStatus.CALCULATED);
        payrollPeriodRepository.save(period);

        // payroll.events (Section 16). Written to the outbox inside this same transaction, so the
        // event and the CALCULATED status can never disagree.
        Map<String, Object> calculatedPayload = new HashMap<>();
        calculatedPayload.put("payrollPeriodId", period.getId());
        calculatedPayload.put("periodMonth", period.getPeriodMonth());
        calculatedPayload.put("periodYear", period.getPeriodYear());
        calculatedPayload.put("employeeCount", processedCount);
        calculatedPayload.put("totalNetPay", totalNet);
        outboxWriter.append(organizationId, "PayrollPeriod", String.valueOf(period.getId()),
                "PayrollCalculated", calculatedPayload);

        log.info("Calculated payroll for period {}/{}: {} employees processed",
                period.getPeriodMonth(), period.getPeriodYear(), processedCount);

        return new PayrollSummaryResponse(
                period.getId(), period.getPeriodMonth(), period.getPeriodYear(),
                period.getStatus().name(), processedCount, totalGross, totalDeductions, totalNet
        );
    }

    private void populatePayslip(
            Payslip payslip, EmployeeRef empRef, SalaryStructure structure,
            PayrollPeriod period, Integer customEffectiveDays, Integer customLopDays) {

        int totalDays = YearMonth.of(period.getPeriodYear(), period.getPeriodMonth()).lengthOfMonth();
        int lop = customLopDays != null ? Math.max(0, customLopDays) : 0;
        int effectiveDays = customEffectiveDays != null ?
                Math.min(totalDays, Math.max(0, customEffectiveDays)) : (totalDays - lop);

        BigDecimal ratio = BigDecimal.valueOf(effectiveDays)
                .divide(BigDecimal.valueOf(totalDays), 10, RoundingMode.HALF_UP);

        BigDecimal masterBasic = structure.getBasicSalary();
        BigDecimal actualBasic = masterBasic.multiply(ratio).setScale(2, RoundingMode.HALF_UP);

        BigDecimal masterGross = masterBasic;
        BigDecimal actualGross = actualBasic;
        BigDecimal totalDeductions = BigDecimal.ZERO;

        payslip.getLineItems().clear();

        // 1. Basic Salary Line Item
        PayslipLineItem basicItem = PayslipLineItem.builder()
                .payslip(payslip)
                .type(ComponentType.EARNING)
                .name("BASIC")
                .masterAmount(masterBasic)
                .amount(actualBasic)
                .build();
        payslip.getLineItems().add(basicItem);

        // 2. Components Line Items
        if (structure.getComponents() != null) {
            for (SalaryComponent component : structure.getComponents()) {
                BigDecimal masterCompAmount;
                BigDecimal actualCompAmount;

                if (component.getCalculationType() == CalculationType.PERCENTAGE) {
                    masterCompAmount = masterBasic.multiply(component.getValue())
                            .divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
                    actualCompAmount = actualBasic.multiply(component.getValue())
                            .divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
                } else {
                    masterCompAmount = component.getValue();
                    if (component.getComponentType() == ComponentType.EARNING) {
                        actualCompAmount = masterCompAmount.multiply(ratio).setScale(2, RoundingMode.HALF_UP);
                    } else {
                        // Deductions (fixed) usually stay fixed or proportionate
                        actualCompAmount = masterCompAmount;
                    }
                }

                PayslipLineItem item = PayslipLineItem.builder()
                        .payslip(payslip)
                        .type(component.getComponentType())
                        .name(component.getComponentName())
                        .masterAmount(component.getComponentType() == ComponentType.EARNING ? masterCompAmount : null)
                        .amount(actualCompAmount)
                        .build();
                payslip.getLineItems().add(item);

                if (component.getComponentType() == ComponentType.EARNING) {
                    masterGross = masterGross.add(masterCompAmount);
                    actualGross = actualGross.add(actualCompAmount);
                } else {
                    totalDeductions = totalDeductions.add(actualCompAmount);
                }
            }
        }

        BigDecimal netPay = actualGross.subtract(totalDeductions);

        // Populate Employee Snapshot
        payslip.setEmployeeName((empRef.getFirstName() != null ? empRef.getFirstName() : "") + " " +
                (empRef.getLastName() != null ? empRef.getLastName() : "").trim());
        payslip.setDesignation(empRef.getDesignation());
        payslip.setDepartment(empRef.getDepartment());
        payslip.setWorkLocation(empRef.getWorkLocation());
        payslip.setJoiningDate(empRef.getJoiningDate());
        payslip.setBankName(empRef.getBankName());
        payslip.setBankAccountNumber(empRef.getBankAccountNumber());
        payslip.setPanNumber(empRef.getPanNumber());
        payslip.setPfNumber(empRef.getPfNumber());
        payslip.setPfUan(empRef.getPfUan());

        // Populate work days
        payslip.setTotalWorkingDays(totalDays);
        payslip.setEffectiveWorkDays(effectiveDays);
        payslip.setLopDays(lop);

        // Populate financials
        payslip.setMasterGrossEarnings(masterGross);
        payslip.setGrossEarnings(actualGross);
        payslip.setTotalDeductions(totalDeductions);
        payslip.setNetPay(netPay);
        payslip.setNetPayInWords(NumberToWordsUtil.convertToIndianCurrencyWords(netPay));

        payslip.setProrated(effectiveDays < totalDays);
        payslip.setProratedDays(effectiveDays);
        payslip.setLocked(false);
        payslip.setGeneratedAt(LocalDateTime.now());
    }

    private EmployeeRef syncEmployeeFromService(UUID organizationId, String employeeId) {
        log.info("Fetching employee info from Employee Service for: {}", employeeId);
        try {
            Map<String, Object> data = employeeServiceClient.getEmployeeInternal(employeeId);
            if (data == null || data.isEmpty()) {
                throw new ResourceNotFoundException("Employee not found in Employee Service: " + employeeId);
            }

            EmployeeRef ref = EmployeeRef.builder()
                    .organizationId(organizationId)
                    .employeeId(employeeId)
                    .firstName((String) data.get("firstName"))
                    .lastName((String) data.get("lastName"))
                    .department((String) data.get("department"))
                    .designation((String) data.get("jobTitle"))
                    .workLocation((String) data.get("workLocation"))
                    .panNumber((String) data.get("panCardNumber"))
                    .pfNumber((String) data.get("pfNumber"))
                    .pfUan((String) data.get("pfUan"))
                    .bankAccountNumber((String) data.get("bankAccountNumber"))
                    .bankName((String) data.get("bankName"))
                    .ifscCode((String) data.get("ifscCode"))
                    .status(EmployeeRefStatus.ACTIVE)
                    .lastSyncedAt(LocalDateTime.now())
                    .build();

            return employeeRefRepository.save(ref);
        } catch (Exception e) {
            log.error("Failed to sync employee {} from Employee Service: {}", employeeId, e.getMessage());
            throw new ResourceNotFoundException("Employee not found: " + employeeId);
        }
    }

    @Override
    @Transactional
    @RequirePermission("payroll.approve")
    public PayrollPeriodResponse approvePayroll(Long periodId) {
        UUID organizationId = TenantContext.getOrganizationId();
        PayrollPeriod period = payrollPeriodRepository.findByOrganizationIdAndId(organizationId, periodId)
                .orElseThrow(() -> new ResourceNotFoundException("Payroll period not found: " + periodId));

        if (period.getStatus() != PayrollStatus.CALCULATED) {
            throw new PayrollProcessingException(
                    "Can only approve CALCULATED payroll, current status: " + period.getStatus());
        }

        period.setStatus(PayrollStatus.APPROVED);
        PayrollPeriod saved = payrollPeriodRepository.save(period);

        Map<String, Object> approvedPayload = new HashMap<>();
        approvedPayload.put("payrollPeriodId", period.getId());
        approvedPayload.put("periodMonth", period.getPeriodMonth());
        approvedPayload.put("periodYear", period.getPeriodYear());
        approvedPayload.put("approvedBy", TenantContext.getUserId());
        outboxWriter.append(organizationId, "PayrollPeriod", String.valueOf(period.getId()),
                "PayrollApproved", approvedPayload);

        log.info("Approved payroll for period {}/{}", period.getPeriodMonth(), period.getPeriodYear());
        return PayrollPeriodResponse.from(saved);
    }

    @Override
    @Transactional
    @RequirePermission("payroll.process")
    public PayrollPeriodResponse processPayroll(Long periodId) {
        UUID organizationId = TenantContext.getOrganizationId();
        PayrollPeriod period = payrollPeriodRepository.findByOrganizationIdAndId(organizationId, periodId)
                .orElseThrow(() -> new ResourceNotFoundException("Payroll period not found: " + periodId));

        if (period.getStatus() != PayrollStatus.APPROVED) {
            throw new PayrollProcessingException(
                    "Can only process APPROVED payroll, current status: " + period.getStatus());
        }

        period.setStatus(PayrollStatus.PROCESSED);
        period.setProcessedAt(LocalDateTime.now());

        // Lock all payslips for this period
        List<Payslip> payslips = payslipRepository.findByPayrollPeriod(period);
        payslips.forEach(p -> p.setLocked(true));
        payslipRepository.saveAll(payslips);

        PayrollPeriod saved = payrollPeriodRepository.save(period);

        Map<String, Object> processedPayload = new HashMap<>();
        processedPayload.put("payrollPeriodId", period.getId());
        processedPayload.put("periodMonth", period.getPeriodMonth());
        processedPayload.put("periodYear", period.getPeriodYear());
        processedPayload.put("payslipCount", payslips.size());
        outboxWriter.append(organizationId, "PayrollPeriod", String.valueOf(period.getId()),
                "PayrollProcessed", processedPayload);

        // Note: PROCESSED means "calculated, approved and locked" — it does not mean anyone has been
        // paid. Disbursement is the separate, separately-authorised step in
        // PayrollDisbursementService, so that releasing money is never an accidental side effect of
        // finalising a calculation.
        log.info("Processed payroll for period {}/{} — {} payslips locked, awaiting disbursement",
                period.getPeriodMonth(), period.getPeriodYear(), payslips.size());
        return PayrollPeriodResponse.from(saved);
    }

    @Override
    @RequirePermission("payroll.view")
    public PayrollPeriodResponse getPayrollPeriod(Long periodId) {
        PayrollPeriod period = payrollPeriodRepository
                .findByOrganizationIdAndId(TenantContext.getOrganizationId(), periodId)
                .orElseThrow(() -> new ResourceNotFoundException("Payroll period not found: " + periodId));
        return PayrollPeriodResponse.from(period);
    }

    @Override
    @RequirePermission("payroll.view")
    public PayslipResponse getPayslip(Long payslipId) {
        Payslip payslip = payslipRepository
                .findByOrganizationIdAndId(TenantContext.getOrganizationId(), payslipId)
                .orElseThrow(() -> new ResourceNotFoundException("Payslip not found: " + payslipId));
        return PayslipResponse.from(payslip);
    }

    @Override
    @RequirePermission("payroll.view")
    public List<PayslipResponse> getPayslipsByEmployee(String employeeId) {
        EmployeeRef ref = employeeRefRepository
                .findByOrganizationIdAndEmployeeId(TenantContext.getOrganizationId(), employeeId)
                .orElseThrow(() -> new ResourceNotFoundException("Employee not found: " + employeeId));
        return payslipRepository.findByEmployeeRef(ref).stream()
                .map(PayslipResponse::from).toList();
    }

    @Override
    @RequirePermission("payroll.view")
    public String generatePayslipHtml(Long payslipId) {
        Payslip payslip = payslipRepository
                .findByOrganizationIdAndId(TenantContext.getOrganizationId(), payslipId)
                .orElseThrow(() -> new ResourceNotFoundException("Payslip not found: " + payslipId));

        String monthName = YearMonth.of(payslip.getPayrollPeriod().getPeriodYear(),
                payslip.getPayrollPeriod().getPeriodMonth())
                .format(DateTimeFormatter.ofPattern("MMM yyyy", Locale.ENGLISH));

        DateTimeFormatter joiningDateFormatter = DateTimeFormatter.ofPattern("dd MMM yyyy", Locale.ENGLISH);
        String formattedJoiningDate = payslip.getJoiningDate() != null ?
                payslip.getJoiningDate().format(joiningDateFormatter) : "N/A";

        String printDate = LocalDateTime.now().format(DateTimeFormatter.ofPattern("dd MMM yyyy, hh:mm a", Locale.ENGLISH));

        List<PayslipLineItem> earnings = payslip.getLineItems().stream()
                .filter(i -> i.getType() == ComponentType.EARNING).toList();
        List<PayslipLineItem> deductions = payslip.getLineItems().stream()
                .filter(i -> i.getType() == ComponentType.DEDUCTION).toList();

        int maxRows = Math.max(earnings.size(), deductions.size());

        StringBuilder tableRows = new StringBuilder();
        for (int i = 0; i < maxRows; i++) {
            tableRows.append("<tr>\n");
            // Earning
            if (i < earnings.size()) {
                PayslipLineItem e = earnings.get(i);
                tableRows.append("  <td style='padding: 6px 10px; border-right: 1px solid #333;'>").append(e.getName()).append("</td>\n");
                tableRows.append("  <td style='padding: 6px 10px; text-align: right;'>").append(e.getMasterAmount() != null ? e.getMasterAmount().toPlainString() : "-").append("</td>\n");
                tableRows.append("  <td style='padding: 6px 10px; text-align: right; border-right: 2px solid #333;'>").append(e.getAmount().toPlainString()).append("</td>\n");
            } else {
                tableRows.append("  <td style='padding: 6px 10px; border-right: 1px solid #333;'></td>\n");
                tableRows.append("  <td style='padding: 6px 10px;'></td>\n");
                tableRows.append("  <td style='padding: 6px 10px; border-right: 2px solid #333;'></td>\n");
            }

            // Deduction
            if (i < deductions.size()) {
                PayslipLineItem d = deductions.get(i);
                tableRows.append("  <td style='padding: 6px 10px; border-right: 1px solid #333;'>").append(d.getName()).append("</td>\n");
                tableRows.append("  <td style='padding: 6px 10px; text-align: right;'>").append(d.getAmount().toPlainString()).append("</td>\n");
            } else {
                tableRows.append("  <td style='padding: 6px 10px; border-right: 1px solid #333;'></td>\n");
                tableRows.append("  <td style='padding: 6px 10px;'></td>\n");
            }
            tableRows.append("</tr>\n");
        }

        String masterGrossStr = payslip.getMasterGrossEarnings() != null ? payslip.getMasterGrossEarnings().toPlainString() : payslip.getGrossEarnings().toPlainString();

        return "<!DOCTYPE html>\n" +
                "<html>\n" +
                "<head>\n" +
                "  <meta charset='utf-8'>\n" +
                "  <title>Payslip - " + payslip.getEmployeeName() + " (" + monthName + ")</title>\n" +
                "  <style>\n" +
                "    body { font-family: 'Segoe UI', Arial, sans-serif; margin: 20px; font-size: 13px; color: #111; }\n" +
                "    .payslip-box { max-width: 850px; margin: 0 auto; border: 2px solid #222; padding: 15px; box-sizing: border-box; }\n" +
                "    .header-table { width: 100%; border-collapse: collapse; margin-bottom: 8px; }\n" +
                "    .title-box { text-align: center; font-size: 15px; font-weight: bold; padding: 6px 0; border-top: 1px solid #333; border-bottom: 1px solid #333; margin: 10px 0; }\n" +
                "    .details-table { width: 100%; border-collapse: collapse; margin-bottom: 12px; font-size: 12px; }\n" +
                "    .details-table td { padding: 3px 8px; vertical-align: top; }\n" +
                "    .details-table .label { font-weight: 500; width: 18%; }\n" +
                "    .details-table .val { width: 32%; }\n" +
                "    .data-table { width: 100%; border-collapse: collapse; border: 1px solid #333; margin-top: 5px; font-size: 12px; }\n" +
                "    .data-table th { background: #f0f0f0; padding: 6px 10px; font-weight: bold; border-bottom: 1px solid #333; }\n" +
                "    .data-table td { font-size: 12px; }\n" +
                "    .totals-row td { font-weight: bold; border-top: 1px solid #333; border-bottom: 1px solid #333; padding: 7px 10px; background: #fafafa; }\n" +
                "    .net-pay-box { border-bottom: 1px solid #333; padding: 10px 8px; margin-top: 0; }\n" +
                "    .footer-note { text-align: center; font-size: 11px; margin-top: 15px; font-style: italic; }\n" +
                "    .print-date { font-size: 11px; color: #555; margin-bottom: 8px; }\n" +
                "    @media print {\n" +
                "      body { margin: 0; }\n" +
                "      .payslip-box { border: 1.5px solid #000; }\n" +
                "    }\n" +
                "  </style>\n" +
                "</head>\n" +
                "<body>\n" +
                "  <div class='print-date'>Print Date: " + printDate + "</div>\n" +
                "  <div class='payslip-box'>\n" +
                "    <table class='header-table'>\n" +
                "      <tr>\n" +
                "        <td style='width: 70px; vertical-align: middle;'>\n" +
                "          <div style='width: 50px; height: 50px; background: #1a56db; border-radius: 50%; display: flex; align-items: center; justify-content: center; color: #fff; font-weight: bold; font-size: 18px;'>IO</div>\n" +
                "        </td>\n" +
                "        <td style='vertical-align: middle;'>\n" +
                "          <div style='font-size: 18px; font-weight: bold; letter-spacing: 0.5px;'>INVENTORYOPS PRIVATE LIMITED</div>\n" +
                "          <div style='font-size: 11px; color: #444; margin-top: 2px;'>Tower B, 5th Floor, Silicon Valley Tech Park, Whitefield, Bangalore, Karnataka, India, 560066</div>\n" +
                "        </td>\n" +
                "      </tr>\n" +
                "    </table>\n" +
                "\n" +
                "    <div class='title-box'>Payslip for the month of " + monthName + "</div>\n" +
                "\n" +
                "    <table class='details-table'>\n" +
                "      <tr>\n" +
                "        <td class='label'>Name:</td><td class='val'>" + nullSafe(payslip.getEmployeeName()) + "</td>\n" +
                "        <td class='label'>Employee No:</td><td class='val'>" + nullSafe(payslip.getEmployeeRef().getEmployeeId()) + "</td>\n" +
                "      </tr>\n" +
                "      <tr>\n" +
                "        <td class='label'>Joining Date:</td><td class='val'>" + formattedJoiningDate + "</td>\n" +
                "        <td class='label'>Bank Name:</td><td class='val'>" + nullSafe(payslip.getBankName()) + "</td>\n" +
                "      </tr>\n" +
                "      <tr>\n" +
                "        <td class='label'>Designation:</td><td class='val'>" + nullSafe(payslip.getDesignation()) + "</td>\n" +
                "        <td class='label'>Bank Account No:</td><td class='val'>" + nullSafe(payslip.getBankAccountNumber()) + "</td>\n" +
                "      </tr>\n" +
                "      <tr>\n" +
                "        <td class='label'>Department:</td><td class='val'>" + nullSafe(payslip.getDepartment()) + "</td>\n" +
                "        <td class='label'>PAN Number:</td><td class='val'>" + nullSafe(payslip.getPanNumber()) + "</td>\n" +
                "      </tr>\n" +
                "      <tr>\n" +
                "        <td class='label'>Location:</td><td class='val'>" + nullSafe(payslip.getWorkLocation()) + "</td>\n" +
                "        <td class='label'>PF No:</td><td class='val'>" + nullSafe(payslip.getPfNumber()) + "</td>\n" +
                "      </tr>\n" +
                "      <tr>\n" +
                "        <td class='label'>Effective Work Days:</td><td class='val'>" + (payslip.getEffectiveWorkDays() != null ? payslip.getEffectiveWorkDays() : 0) + "</td>\n" +
                "        <td class='label'>PF UAN:</td><td class='val'>" + nullSafe(payslip.getPfUan()) + "</td>\n" +
                "      </tr>\n" +
                "      <tr>\n" +
                "        <td class='label'>LOP:</td><td class='val'>" + (payslip.getLopDays() != null ? payslip.getLopDays() : 0) + "</td>\n" +
                "        <td class='label'></td><td class='val'></td>\n" +
                "      </tr>\n" +
                "    </table>\n" +
                "\n" +
                "    <table class='data-table'>\n" +
                "      <thead>\n" +
                "        <tr>\n" +
                "          <th style='text-align: left; width: 30%; border-right: 1px solid #333;'>Earnings</th>\n" +
                "          <th style='text-align: right; width: 10%;'>Master</th>\n" +
                "          <th style='text-align: right; width: 10%; border-right: 2px solid #333;'>Amount</th>\n" +
                "          <th style='text-align: left; width: 35%; border-right: 1px solid #333;'>Deductions</th>\n" +
                "          <th style='text-align: right; width: 15%;'>Amount</th>\n" +
                "        </tr>\n" +
                "      </thead>\n" +
                "      <tbody>\n" +
                tableRows.toString() +
                "        <tr class='totals-row'>\n" +
                "          <td style='border-right: 1px solid #333;'>Total Earnings</td>\n" +
                "          <td style='text-align: right;'>" + masterGrossStr + "</td>\n" +
                "          <td style='text-align: right; border-right: 2px solid #333;'>" + payslip.getGrossEarnings().toPlainString() + "</td>\n" +
                "          <td style='border-right: 1px solid #333;'>Total Deductions</td>\n" +
                "          <td style='text-align: right;'>" + payslip.getTotalDeductions().toPlainString() + "</td>\n" +
                "        </tr>\n" +
                "      </tbody>\n" +
                "    </table>\n" +
                "\n" +
                "    <div class='net-pay-box'>\n" +
                "      <div style='display: flex; justify-content: space-between; align-items: baseline;'>\n" +
                "        <span style='font-weight: bold; font-size: 14px;'>Net Pay for the Month</span>\n" +
                "        <span style='font-weight: bold; font-size: 16px;'>" + payslip.getNetPay().toPlainString() + "</span>\n" +
                "      </div>\n" +
                "      <div style='font-size: 12px; margin-top: 4px; font-style: italic;'>(" + nullSafe(payslip.getNetPayInWords()) + ")</div>\n" +
                "    </div>\n" +
                "\n" +
                "    <div class='footer-note'>This is a system generated payslip and does not require signature.</div>\n" +
                "  </div>\n" +
                "</body>\n" +
                "</html>";
    }

    private String nullSafe(String val) {
        return val != null ? val : "";
    }
}
