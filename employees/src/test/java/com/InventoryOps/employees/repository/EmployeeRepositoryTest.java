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
import java.util.UUID;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DataJpaTest
@ActiveProfiles("test")
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.ANY)
@Import(com.InventoryOps.employees.config.JpaAuditingConfig.class)
class EmployeeRepositoryTest {

    /** Every employee row is now owned by an organization (Section 4). */
    private static final UUID ORG = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final UUID OTHER_ORG = UUID.fromString("00000000-0000-0000-0000-000000000002");

    @Autowired
    private EmployeeRepository employeeRepository;

    @Test
    void save_andFindByEmployeeId() {
        Employee e = Employee.builder()
                .organizationId(ORG)
                .employeeId("EMP-1")
                .firstName("Test")
                .aadharNumber("111")
                .joiningDate(LocalDate.now())
                .employmentStatus(EmploymentStatus.ACTIVE)
                .build();
        employeeRepository.saveAndFlush(e);

        Optional<Employee> found = employeeRepository.findByOrganizationIdAndEmployeeId(ORG, "EMP-1");
        assertThat(found).isPresent();
        assertThat(found.get().getFirstName()).isEqualTo("Test");
    }

    @Test
    void findByAadharNumber_success() {
        Employee e = Employee.builder()
                .organizationId(ORG)
                .employeeId("EMP-2")
                .firstName("Test")
                .aadharNumber("222")
                .joiningDate(LocalDate.now())
                .employmentStatus(EmploymentStatus.ACTIVE)
                .build();
        employeeRepository.saveAndFlush(e);

        Optional<Employee> found = employeeRepository.findByOrganizationIdAndAadharNumber(ORG, "222");
        assertThat(found).isPresent();
    }

    @Test
    void uniqueConstraint_aadhar_violated() {
        Employee e1 = Employee.builder().organizationId(ORG).employeeId("EMP-3").firstName("Test1").aadharNumber("333").joiningDate(LocalDate.now()).employmentStatus(EmploymentStatus.ACTIVE).build();
        Employee e2 = Employee.builder().organizationId(ORG).employeeId("EMP-4").firstName("Test2").aadharNumber("333").joiningDate(LocalDate.now()).employmentStatus(EmploymentStatus.ACTIVE).build();
        
        employeeRepository.saveAndFlush(e1);
        assertThatThrownBy(() -> employeeRepository.saveAndFlush(e2))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void findByDepartment_filtered() {
        Employee e1 = Employee.builder().organizationId(ORG).employeeId("EMP-5").firstName("A").aadharNumber("555").department(Department.IT).joiningDate(LocalDate.now()).employmentStatus(EmploymentStatus.ACTIVE).build();
        Employee e2 = Employee.builder().organizationId(ORG).employeeId("EMP-6").firstName("B").aadharNumber("666").department(Department.SALES).joiningDate(LocalDate.now()).employmentStatus(EmploymentStatus.ACTIVE).build();
        
        employeeRepository.save(e1);
        employeeRepository.save(e2);
        employeeRepository.flush();

        List<Employee> it = employeeRepository.findByOrganizationIdAndDepartment(ORG, Department.IT);
        assertThat(it).hasSize(1);
        assertThat(it.get(0).getDepartment()).isEqualTo(Department.IT);
    }

    @Test
    void findByEmploymentStatus_filtered() {
        Employee e1 = Employee.builder().organizationId(ORG).employeeId("EMP-7").firstName("A").aadharNumber("777").joiningDate(LocalDate.now()).employmentStatus(EmploymentStatus.ACTIVE).build();
        Employee e2 = Employee.builder().organizationId(ORG).employeeId("EMP-8").firstName("B").aadharNumber("888").joiningDate(LocalDate.now()).employmentStatus(EmploymentStatus.TERMINATED).build();
        
        employeeRepository.save(e1);
        employeeRepository.save(e2);
        employeeRepository.flush();

        List<Employee> active = employeeRepository.findByOrganizationIdAndEmploymentStatus(ORG, EmploymentStatus.ACTIVE);
        assertThat(active).hasSize(1);
    }

    @Test
    void selfReferencing_manager() {
        Employee manager = Employee.builder().organizationId(ORG).employeeId("MGR-1").firstName("Manager").aadharNumber("998").joiningDate(LocalDate.now()).employmentStatus(EmploymentStatus.ACTIVE).build();
        manager = employeeRepository.saveAndFlush(manager);

        Employee emp = Employee.builder().organizationId(ORG).employeeId("EMP-9").firstName("Worker").aadharNumber("999").joiningDate(LocalDate.now()).employmentStatus(EmploymentStatus.ACTIVE).managerId(manager.getId()).build();
        emp = employeeRepository.saveAndFlush(emp);

        List<Employee> directReports = employeeRepository.findByOrganizationIdAndManagerId(ORG, manager.getId());
        assertThat(directReports).hasSize(1);
        assertThat(directReports.get(0).getFirstName()).isEqualTo("Worker");
    }
}
