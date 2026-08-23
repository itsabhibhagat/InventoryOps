package com.InventoryOps.payroll.repository;

import com.InventoryOps.payroll.entity.EmployeeRef;
import com.InventoryOps.payroll.entity.PayrollPeriod;
import com.InventoryOps.payroll.entity.Payslip;
import com.InventoryOps.payroll.enums.PayslipPaymentStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface PayslipRepository extends JpaRepository<Payslip, Long> {

    Optional<Payslip> findByPayrollPeriodAndEmployeeRef(PayrollPeriod period, EmployeeRef employeeRef);

    List<Payslip> findByEmployeeRef(EmployeeRef employeeRef);

    List<Payslip> findByPayrollPeriod(PayrollPeriod period);

    List<Payslip> findByPayrollPeriodAndPaymentStatusIn(PayrollPeriod period, List<PayslipPaymentStatus> statuses);

    Optional<Payslip> findByOrganizationIdAndId(UUID organizationId, Long id);

    /**
     * Unscoped by design: this is the lookup used when Payment Service reports back on
     * payment.events. A payment intent id is globally unique and IS the correlation key; the
     * organization is then read from the payslip it resolves to and checked against the event.
     */
    Optional<Payslip> findByPaymentIntentId(String paymentIntentId);
}
