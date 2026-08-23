package com.InventoryOps.payroll.entity;

import com.InventoryOps.payroll.enums.PayslipPaymentStatus;
import jakarta.persistence.*;
import lombok.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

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

    @Column(name = "organization_id", nullable = false, updatable = false)
    private UUID organizationId;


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

    // ---------------------------------------------------------------- disbursement
    // A payslip is a calculation until the money lands. These fields are the missing half of the
    // Payroll -> Payment -> Payroll loop described in Section 14: Payment reports back on
    // payment.events and the payslip records whether the employee was actually paid.

    @Enumerated(EnumType.STRING)
    @Column(name = "payment_status", nullable = false, length = 20)
    @Builder.Default
    private PayslipPaymentStatus paymentStatus = PayslipPaymentStatus.NOT_STARTED;

    @Column(name = "payment_intent_id", length = 50)
    private String paymentIntentId;

    @Column(name = "payout_batch_id", length = 50)
    private String payoutBatchId;

    @Column(name = "paid_at")
    private LocalDateTime paidAt;

    @Column(name = "payment_failure_reason", columnDefinition = "TEXT")
    private String paymentFailureReason;

    /** Bank account the payment was actually sent to, snapshotted at disbursement time. */
    @Column(name = "paid_to_account", length = 50)
    private String paidToAccount;

    @OneToMany(mappedBy = "payslip", cascade = CascadeType.ALL, orphanRemoval = true)
    @Builder.Default
    private List<PayslipLineItem> lineItems = new ArrayList<>();

    @PrePersist
    protected void onCreate() {
        if (generatedAt == null) generatedAt = LocalDateTime.now();
        if (paymentStatus == null) paymentStatus = PayslipPaymentStatus.NOT_STARTED;
    }
}
