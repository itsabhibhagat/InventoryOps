package com.InventoryOps.payroll.repository;

import com.InventoryOps.payroll.entity.PayrollPeriod;
import com.InventoryOps.payroll.enums.PayrollStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface PayrollPeriodRepository extends JpaRepository<PayrollPeriod, Long> {

    Optional<PayrollPeriod> findByOrganizationIdAndPeriodMonthAndPeriodYear(
            UUID organizationId, int month, int year);

    Optional<PayrollPeriod> findByOrganizationIdAndId(UUID organizationId, Long id);

    List<PayrollPeriod> findByOrganizationIdAndStatus(UUID organizationId, PayrollStatus status);
}
