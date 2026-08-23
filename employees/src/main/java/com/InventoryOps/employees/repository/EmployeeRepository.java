package com.InventoryOps.employees.repository;

import com.InventoryOps.employees.entity.Employee;
import com.InventoryOps.employees.enums.Department;
import com.InventoryOps.employees.enums.EmploymentStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Every finder is tenant-scoped (Section 4). The unscoped variants that used to exist here were the
 * mechanism by which one organization could read another's employee records — including their bank
 * account numbers — simply by knowing an employee id.
 */
@Repository
public interface EmployeeRepository extends JpaRepository<Employee, Long> {

    Optional<Employee> findByOrganizationIdAndEmployeeId(UUID organizationId, String employeeId);

    Page<Employee> findByOrganizationId(UUID organizationId, Pageable pageable);

    List<Employee> findByOrganizationIdAndDepartment(UUID organizationId, Department department);

    List<Employee> findByOrganizationIdAndEmploymentStatus(UUID organizationId, EmploymentStatus status);

    List<Employee> findByOrganizationIdAndManagerId(UUID organizationId, Long managerId);

    /**
     * Aadhaar uniqueness is checked per organization: the same person can legitimately be on the
     * payroll of two different companies on this platform.
     */
    Optional<Employee> findByOrganizationIdAndAadharNumber(UUID organizationId, String aadharNumber);

    boolean existsByOrganizationIdAndAadharNumber(UUID organizationId, String aadharNumber);

    boolean existsByOrganizationIdAndEmployeeId(UUID organizationId, String employeeId);

    @Query(value = "SELECT nextval('employee_id_seq')", nativeQuery = true)
    Long getNextEmployeeIdSequence();
}
