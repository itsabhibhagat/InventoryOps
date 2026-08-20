package com.InventoryOps.employees.repository;

import com.InventoryOps.employees.entity.Employee;
import com.InventoryOps.employees.enums.Department;
import com.InventoryOps.employees.enums.EmploymentStatus;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.context.ActiveProfiles;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DataJpaTest
@ActiveProfiles("test")
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.ANY)
@Import(com.InventoryOps.employees.config.JpaAuditingConfig.class)
class EmployeeRepositoryTest {

    @Autowired
    private EmployeeRepository employeeRepository;

    @Test
    void save_andFindByEmployeeId() {
        Employee e = Employee.builder()
                .employeeId("EMP-1")
                .firstName("Test")
                .aadharNumber("111")
                .joiningDate(LocalDate.now())
                .employmentStatus(EmploymentStatus.ACTIVE)
                .build();
        employeeRepository.saveAndFlush(e);

        Optional<Employee> found = employeeRepository.findByEmployeeId("EMP-1");
        assertThat(found).isPresent();
        assertThat(found.get().getFirstName()).isEqualTo("Test");
    }

    @Test
    void findByAadharNumber_success() {
        Employee e = Employee.builder()
                .employeeId("EMP-2")
                .firstName("Test")
                .aadharNumber("222")
                .joiningDate(LocalDate.now())
                .employmentStatus(EmploymentStatus.ACTIVE)
                .build();
        employeeRepository.saveAndFlush(e);

        Optional<Employee> found = employeeRepository.findByAadharNumber("222");
        assertThat(found).isPresent();
    }

    @Test
    void uniqueConstraint_aadhar_violated() {
        Employee e1 = Employee.builder().employeeId("EMP-3").firstName("Test1").aadharNumber("333").build();
        Employee e2 = Employee.builder().employeeId("EMP-4").firstName("Test2").aadharNumber("333").build();
        
        employeeRepository.saveAndFlush(e1);
        assertThatThrownBy(() -> employeeRepository.saveAndFlush(e2))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void findByDepartment_filtered() {
        Employee e1 = Employee.builder().employeeId("EMP-5").firstName("A").aadharNumber("555").department(Department.IT).build();
        Employee e2 = Employee.builder().employeeId("EMP-6").firstName("B").aadharNumber("666").department(Department.SALES).build();
        
        employeeRepository.save(e1);
        employeeRepository.save(e2);
        employeeRepository.flush();

        List<Employee> it = employeeRepository.findByDepartment(Department.IT);
        assertThat(it).hasSize(1);
        assertThat(it.get(0).getDepartment()).isEqualTo(Department.IT);
    }

    @Test
    void findByEmploymentStatus_filtered() {
        Employee e1 = Employee.builder().employeeId("EMP-7").firstName("A").aadharNumber("777").employmentStatus(EmploymentStatus.ACTIVE).build();
        Employee e2 = Employee.builder().employeeId("EMP-8").firstName("B").aadharNumber("888").employmentStatus(EmploymentStatus.TERMINATED).build();
        
        employeeRepository.save(e1);
        employeeRepository.save(e2);
        employeeRepository.flush();

        List<Employee> active = employeeRepository.findByEmploymentStatus(EmploymentStatus.ACTIVE);
        assertThat(active).hasSize(1);
    }

    @Test
    void selfReferencing_manager() {
        Employee manager = Employee.builder().employeeId("MGR-1").firstName("Manager").aadharNumber("998").build();
        manager = employeeRepository.saveAndFlush(manager);

        Employee emp = Employee.builder().employeeId("EMP-9").firstName("Worker").aadharNumber("999").managerId(manager.getId()).build();
        emp = employeeRepository.saveAndFlush(emp);

        List<Employee> directReports = employeeRepository.findByManagerId(manager.getId());
        assertThat(directReports).hasSize(1);
        assertThat(directReports.get(0).getFirstName()).isEqualTo("Worker");
    }
}
