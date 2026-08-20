package com.InventoryOps.payroll.repository;

import com.InventoryOps.payroll.entity.EmployeeRef;
import com.InventoryOps.payroll.enums.EmployeeRefStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface EmployeeRefRepository extends JpaRepository<EmployeeRef, Long> {
    Optional<EmployeeRef> findByEmployeeId(String employeeId);
    List<EmployeeRef> findByStatus(EmployeeRefStatus status);
    boolean existsByEmployeeId(String employeeId);
}
