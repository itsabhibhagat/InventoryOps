package com.InventoryOps.payroll.entity;

import jakarta.persistence.*;
import lombok.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "payslip")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class Payslip {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "payroll_period_id", nullable = false)
    private PayrollPeriod payrollPeriod;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "employee_ref_id", nullable = false)
    private EmployeeRef employeeRef;

    // Snapshot of employee info at time of payslip generation
    @Column(length = 200)
    private String employeeName;

    @Column(length = 50)
    private String designation;

    @Column(length = 50)
    private String department;

    @Column(length = 50)
    private String workLocation;

    private LocalDate joiningDate;

    @Column(length = 100)
    private String bankName;

    @Column(length = 50)
    private String bankAccountNumber;

    @Column(length = 20)
    private String panNumber;

    @Column(length = 50)
    private String pfNumber;

    @Column(length = 50)
    private String pfUan;

    // Work days & LOP
    private Integer totalWorkingDays;
    private Integer effectiveWorkDays;
    private Integer lopDays;

    @Column(precision = 12, scale = 2)
    private BigDecimal masterGrossEarnings;

    @Column(nullable = false, precision = 12, scale = 2)
    private BigDecimal grossEarnings;

    @Column(nullable = false, precision = 12, scale = 2)
    private BigDecimal totalDeductions;

    @Column(nullable = false, precision = 12, scale = 2)
    private BigDecimal netPay;

    @Column(length = 255)
    private String netPayInWords;

    @Column(nullable = false)
    private boolean prorated;

    private Integer proratedDays;

    @Column(nullable = false)
    private boolean locked;

    private LocalDateTime generatedAt;

    @OneToMany(mappedBy = "payslip", cascade = CascadeType.ALL, orphanRemoval = true)
    @Builder.Default
    private List<PayslipLineItem> lineItems = new ArrayList<>();

    @PrePersist
    protected void onCreate() {
        if (generatedAt == null) generatedAt = LocalDateTime.now();
    }
}
