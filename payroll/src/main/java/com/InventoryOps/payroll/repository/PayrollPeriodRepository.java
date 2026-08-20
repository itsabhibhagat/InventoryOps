package com.InventoryOps.payroll.repository;

import com.InventoryOps.payroll.entity.PayrollPeriod;
import com.InventoryOps.payroll.enums.PayrollStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface PayrollPeriodRepository extends JpaRepository<PayrollPeriod, Long> {
    Optional<PayrollPeriod> findByPeriodMonthAndPeriodYear(int month, int year);
    List<PayrollPeriod> findByStatus(PayrollStatus status);
}
