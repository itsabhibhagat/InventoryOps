package com.InventoryOps.payroll.entity;

import com.InventoryOps.payroll.enums.PayrollStatus;
import jakarta.persistence.*;
import lombok.*;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.UUID;

@Entity
@Table(name = "payroll_period", uniqueConstraints = {
    @UniqueConstraint(name = "uq_period_org_month_year",
            columnNames = {"organization_id", "period_month", "period_year"})
})
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class PayrollPeriod {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "organization_id", nullable = false, updatable = false)
    private UUID organizationId;

    @Column(name = "period_month", nullable = false)
    private int periodMonth;

    @Column(name = "period_year", nullable = false)
    private int periodYear;

    @Column(nullable = false)
    private LocalDate startDate;

    @Column(nullable = false)
    private LocalDate endDate;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private PayrollStatus status;

    private LocalDateTime processedAt;

    /**
     * The Payment Service batch that disbursed this period, once it has been paid. Holding the id
     * here is what lets Finance ask "did October's salaries actually land?" without trawling
     * individual payslips.
     */
    @Column(name = "payout_batch_id", length = 50)
    private String payoutBatchId;

    @Column(name = "disbursed_at")
    private LocalDateTime disbursedAt;

    @PrePersist
    protected void onCreate() {
        if (status == null) status = PayrollStatus.DRAFT;
    }
}
