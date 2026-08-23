package com.InventoryOps.employees.entity;

import com.InventoryOps.employees.enums.*;
import jakarta.persistence.*;

import java.util.UUID;
import lombok.*;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.LastModifiedDate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

import java.time.LocalDate;
import java.time.LocalDateTime;

@Entity
@Table(name = "employees", uniqueConstraints = {
        @UniqueConstraint(name = "uq_employee_org_employee_id", columnNames = {"organization_id", "employee_id"}),
        @UniqueConstraint(name = "uq_employee_org_aadhar", columnNames = {"organization_id", "aadhar_number"})
})
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@EntityListeners(AuditingEntityListener.class)
public class Employee {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "organization_id", nullable = false, updatable = false)
    private UUID organizationId;

    @Column(nullable = false, length = 20)
    private String employeeId;

    @Column(nullable = false, length = 100)
    private String firstName;

    @Column(length = 100)
    private String middleName;

    @Column(length = 100)
    private String lastName;

    @Column(length = 20)
    private String phoneNumber;

    @Column(columnDefinition = "TEXT")
    private String address;

    @Column(length = 20)
    private String emergencyContactNumber;

    @Enumerated(EnumType.STRING)
    @Column(length = 50)
    private Department department;

    @Enumerated(EnumType.STRING)
    @Column(length = 50)
    private JobTitle jobTitle;

    @Enumerated(EnumType.STRING)
    @Column(length = 50)
    private WorkLocation workLocation;

    @Column(nullable = false)
    private LocalDate joiningDate;

    @Column(nullable = false, length = 20)
    private String aadharNumber;

    @Column(length = 20)
    private String panCardNumber;

    @Column(length = 50)
    private String pfNumber;

    @Column(length = 50)
    private String pfUan;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private EmploymentStatus employmentStatus;

    @Column
    private Long managerId;

    @Column(length = 50)
    private String bankAccountNumber;

    @Column(length = 100)
    private String bankName;

    @Column(length = 20)
    private String ifscCode;

    @CreatedDate
    @Column(nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @LastModifiedDate
    @Column(nullable = false)
    private LocalDateTime updatedAt;

    @PrePersist
    protected void onPrePersist() {
        if (joiningDate == null) joiningDate = LocalDate.now();
        if (employmentStatus == null) employmentStatus = EmploymentStatus.ACTIVE;
    }
}
