package com.InventoryOps.employees.repository;

import com.InventoryOps.employees.entity.Employee;
import com.InventoryOps.employees.enums.Department;
import com.InventoryOps.employees.enums.EmploymentStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;
import java.util.List;
import java.util.Optional;

@Repository
public interface EmployeeRepository extends JpaRepository<Employee, Long> {
    Optional<Employee> findByEmployeeId(String employeeId);
    Optional<Employee> findByAadharNumber(String aadharNumber);
    List<Employee> findByDepartment(Department department);
    List<Employee> findByEmploymentStatus(EmploymentStatus status);
    List<Employee> findByManagerId(Long managerId);
    boolean existsByAadharNumber(String aadharNumber);
    boolean existsByEmployeeId(String employeeId);
    
    @Query(value = "SELECT nextval('employee_id_seq')", nativeQuery = true)
    Long getNextEmployeeIdSequence();
}
