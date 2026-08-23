package com.InventoryOps.payroll.repository;

import com.InventoryOps.payroll.entity.EmployeeRef;
import com.InventoryOps.payroll.enums.EmployeeRefStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface EmployeeRefRepository extends JpaRepository<EmployeeRef, Long> {

    Optional<EmployeeRef> findByOrganizationIdAndEmployeeId(UUID organizationId, String employeeId);

    List<EmployeeRef> findByOrganizationIdAndStatus(UUID organizationId, EmployeeRefStatus status);

    boolean existsByOrganizationIdAndEmployeeId(UUID organizationId, String employeeId);

    /**
     * Unscoped fallback used only by the internal labor-rate lookup, which arrives without tenant
     * headers (see {@code TenantFilter.OPTIONAL_TENANT_PATHS}). Do not use it anywhere else.
     */
    Optional<EmployeeRef> findFirstByEmployeeIdOrderByIdAsc(String employeeId);
}
