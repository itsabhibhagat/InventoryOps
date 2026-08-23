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
import com.InventoryOps.payroll.security.RequirePermission;
import com.InventoryOps.payroll.tenant.TenantContext;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The missing link in the architecture: actually paying the payroll.
 *
 * <p>Section 14 describes Payroll calling {@code POST /internal/v1/payments} and then consuming
 * PaymentCompleted/PaymentFailed to mark payslips PAID or FAILED. None of that existed —
 * {@code processPayroll} set a status, locked the payslips and stopped, so a "processed" payroll
 * moved exactly zero rupees.
 *
 * <p>Disbursement is a separate, separately-permissioned step from processing rather than a silent
 * side effect of it: paying several hundred people is the single most consequential action in the
 * system and deserves its own explicit authorisation ({@code payroll.process}) and its own audit
 * event.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class PayrollDisbursementService {

    private static final List<PayslipPaymentStatus> PAYABLE = List.of(
            PayslipPaymentStatus.NOT_STARTED, PayslipPaymentStatus.FAILED, PayslipPaymentStatus.REVERSED);

    private final PayrollPeriodRepository payrollPeriodRepository;
    private final PayslipRepository payslipRepository;
    private final PaymentServiceClient paymentServiceClient;
    private final OutboxWriter outboxWriter;

    @Transactional
    @RequirePermission("payroll.process")
    public DisbursementResponse disburse(Long periodId) {
        UUID organizationId = TenantContext.getOrganizationId();
        PayrollPeriod period = payrollPeriodRepository.findByOrganizationIdAndId(organizationId, periodId)
                .orElseThrow(() -> new ResourceNotFoundException("Payroll period not found: " + periodId));

        if (period.getStatus() != PayrollStatus.PROCESSED) {
            // Approval and processing gate the money. Paying an unapproved payroll would let anyone
            // with disbursement rights bypass the approver entirely.
            throw new PayrollProcessingException(
                    "Payroll must be PROCESSED before it can be disbursed, current status: " + period.getStatus());
        }

        List<Payslip> all = payslipRepository.findByPayrollPeriod(period);
        List<Payslip> payable = all.stream()
                .filter(p -> PAYABLE.contains(p.getPaymentStatus()))
                .filter(p -> p.getNetPay() != null && p.getNetPay().signum() > 0)
                .toList();

        int skipped = all.size() - payable.size();

        if (payable.isEmpty()) {
            log.info("Payroll period {} has nothing left to disburse ({} payslips already paid or zero-value)",
                    periodId, all.size());
            return buildResponse(period, all, skipped);
        }

        List<PaymentDtos.BatchItem> items = new ArrayList<>();
        List<Payslip> unpayable = new ArrayList<>();

        for (Payslip payslip : payable) {
            EmployeeRef employee = payslip.getEmployeeRef();
            String account = payslip.getBankAccountNumber() != null
                    ? payslip.getBankAccountNumber() : employee.getBankAccountNumber();
            String ifsc = employee.getIfscCode();
            String bankName = payslip.getBankName() != null ? payslip.getBankName() : employee.getBankName();

            if (isBlank(account) || isBlank(ifsc)) {
                // Recorded on the payslip rather than thrown: one employee with missing bank details
                // must not block the other 499 salaries, but it must be visible to Finance.
                payslip.setPaymentStatus(PayslipPaymentStatus.FAILED);
                payslip.setPaymentFailureReason("Missing bank account or IFSC on the employee record");
                unpayable.add(payslip);
                continue;
            }

            items.add(new PaymentDtos.BatchItem(
                    String.valueOf(payslip.getId()),
                    employee.getEmployeeId(),
                    payslip.getEmployeeName(),
                    account,
                    bankName,
                    ifsc,
                    payslip.getNetPay(),
                    // Stable across retries and unique per payslip: this single value is what stops
                    // a re-run of the disbursement from paying the same employee twice.
                    "payslip-" + payslip.getId(),
                    "payroll-period-" + period.getId()));
        }

        if (!unpayable.isEmpty()) {
            payslipRepository.saveAll(unpayable);
        }

        if (items.isEmpty()) {
            log.warn("Payroll period {}: no payslip had usable bank details", periodId);
            return buildResponse(period, payslipRepository.findByPayrollPeriod(period), skipped);
        }

        PaymentDtos.BatchRequest request = new PaymentDtos.BatchRequest(
                // Payment enforces one batch per source reference, so a double-submitted
                // disbursement returns the original batch instead of paying twice.
                "payroll-period-" + period.getId(),
                "SALARY", "INR", null, items);

        PaymentDtos.BatchResponse response = paymentServiceClient.createBatchPayout(request);
        applyBatchResult(period, response);

        List<Payslip> refreshed = payslipRepository.findByPayrollPeriod(period);
        BigDecimal total = refreshed.stream()
                .map(Payslip::getNetPay).filter(java.util.Objects::nonNull)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        Map<String, Object> payload = new HashMap<>();
        payload.put("payrollPeriodId", period.getId());
        payload.put("periodMonth", period.getPeriodMonth());
        payload.put("periodYear", period.getPeriodYear());
        payload.put("payoutBatchId", response.batchId());
        payload.put("itemCount", items.size());
        payload.put("totalAmount", total);
        outboxWriter.append(organizationId, "PayrollPeriod", String.valueOf(period.getId()),
                "PayrollDisbursed", payload);

        return buildResponse(period, refreshed, skipped);
    }

    private void applyBatchResult(PayrollPeriod period, PaymentDtos.BatchResponse response) {
        period.setPayoutBatchId(response.batchId());
        period.setDisbursedAt(LocalDateTime.now());
        payrollPeriodRepository.save(period);

        if (response.items() == null) {
            return;
        }
        for (PaymentDtos.ItemResult item : response.items()) {
            Long payslipId = parseLong(item.referenceId());
            if (payslipId == null) {
                continue;
            }
            payslipRepository.findById(payslipId).ifPresent(payslip -> {
                payslip.setPaymentIntentId(item.paymentIntentId());
                payslip.setPayoutBatchId(response.batchId());
                payslip.setPaidToAccount(payslip.getBankAccountNumber());
                if ("FAILED".equals(item.status())) {
                    payslip.setPaymentStatus(PayslipPaymentStatus.FAILED);
                    payslip.setPaymentFailureReason(item.failureReason());
                } else if ("COMPLETED".equals(item.status())) {
                    // Settled synchronously (rare on real bank rails, normal on the simulated one).
                    payslip.setPaymentStatus(PayslipPaymentStatus.PAID);
                    payslip.setPaidAt(LocalDateTime.now());
                } else {
                    // The usual case: accepted by the bank, terminal status arrives later on
                    // payment.events. Deliberately NOT marked PAID yet — "sent" is not "received".
                    payslip.setPaymentStatus(PayslipPaymentStatus.INITIATED);
                    payslip.setPaymentFailureReason(null);
                }
                payslipRepository.save(payslip);
            });
        }
    }

    private DisbursementResponse buildResponse(PayrollPeriod period, List<Payslip> payslips, int skipped) {
        List<DisbursementResponse.Item> items = payslips.stream()
                .map(p -> new DisbursementResponse.Item(
                        p.getEmployeeRef() != null ? p.getEmployeeRef().getEmployeeId() : null,
                        p.getEmployeeName(), p.getPaymentIntentId(),
                        p.getPaymentStatus() != null ? p.getPaymentStatus().name() : null,
                        p.getNetPay(), p.getPaymentFailureReason()))
                .toList();

        int initiated = (int) payslips.stream()
                .filter(p -> p.getPaymentStatus() == PayslipPaymentStatus.INITIATED
                        || p.getPaymentStatus() == PayslipPaymentStatus.PAID).count();
        int failed = (int) payslips.stream()
                .filter(p -> p.getPaymentStatus() == PayslipPaymentStatus.FAILED).count();
        BigDecimal total = payslips.stream()
                .map(Payslip::getNetPay).filter(java.util.Objects::nonNull)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        return new DisbursementResponse(period.getId(), period.getPeriodMonth(), period.getPeriodYear(),
                period.getPayoutBatchId(), period.getPayoutBatchId() == null ? "NOT_DISBURSED" : "SUBMITTED",
                payslips.size(), initiated, failed, skipped, total, items);
    }

    @Transactional(readOnly = true)
    @RequirePermission("payroll.view")
    public DisbursementResponse getDisbursementStatus(Long periodId) {
        PayrollPeriod period = payrollPeriodRepository
                .findByOrganizationIdAndId(TenantContext.getOrganizationId(), periodId)
                .orElseThrow(() -> new ResourceNotFoundException("Payroll period not found: " + periodId));
        return buildResponse(period, payslipRepository.findByPayrollPeriod(period), 0);
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    private static Long parseLong(String value) {
        try {
            return Long.valueOf(value);
        } catch (Exception e) {
            return null;
        }
    }
}
