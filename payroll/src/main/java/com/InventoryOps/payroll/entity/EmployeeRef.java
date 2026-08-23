package com.InventoryOps.payroll.entity;

import com.InventoryOps.payroll.enums.EmployeeRefStatus;
import jakarta.persistence.*;
import lombok.*;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.UUID;

@Entity
@Table(name = "employee_ref", uniqueConstraints =
        @UniqueConstraint(name = "uq_employee_ref_org_employee", columnNames = {"organization_id", "employee_id"}))
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class EmployeeRef {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "organization_id", nullable = false, updatable = false)
    private UUID organizationId;

    @Column(nullable = false, length = 20)
    private String employeeId;

    @Column(length = 100)
    private String firstName;

    @Column(length = 100)
    private String lastName;

    @Column(length = 50)
    private String department;

    @Column(length = 50)
    private String designation;

    @Column(length = 50)
    private String workLocation;

    private LocalDate joiningDate;

    @Column(length = 20)
    private String panNumber;

    @Column(length = 50)
    private String pfNumber;

    @Column(length = 50)
    private String pfUan;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private EmployeeRefStatus status;

    @Column(length = 50)
    private String bankAccountNumber;

    @Column(length = 100)
    private String bankName;

    @Column(length = 20)
    private String ifscCode;

    @Column(nullable = false)
    private LocalDateTime lastSyncedAt;

    @PrePersist
    protected void onCreate() {
        if (status == null) status = EmployeeRefStatus.ACTIVE;
        if (lastSyncedAt == null) lastSyncedAt = LocalDateTime.now();
    }
}
