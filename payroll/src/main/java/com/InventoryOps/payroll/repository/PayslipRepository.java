package com.InventoryOps.payroll.repository;

import com.InventoryOps.payroll.entity.EmployeeRef;
import com.InventoryOps.payroll.entity.Payslip;
import com.InventoryOps.payroll.entity.PayrollPeriod;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface PayslipRepository extends JpaRepository<Payslip, Long> {
    Optional<Payslip> findByPayrollPeriodAndEmployeeRef(PayrollPeriod period, EmployeeRef employeeRef);
    List<Payslip> findByEmployeeRef(EmployeeRef employeeRef);
    List<Payslip> findByPayrollPeriod(PayrollPeriod period);
}
