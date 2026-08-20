package com.InventoryOps.payroll.repository;

import com.InventoryOps.payroll.entity.EmployeeRef;
import com.InventoryOps.payroll.entity.SalaryStructure;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface SalaryStructureRepository extends JpaRepository<SalaryStructure, Long> {
    Optional<SalaryStructure> findByEmployeeRefAndActiveTrue(EmployeeRef employeeRef);
}
