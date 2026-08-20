package com.InventoryOps.payroll.entity;

import com.InventoryOps.payroll.enums.PayrollStatus;
import jakarta.persistence.*;
import lombok.*;
import java.time.LocalDate;
import java.time.LocalDateTime;

@Entity
@Table(name = "payroll_period", uniqueConstraints = {
    @UniqueConstraint(columnNames = {"period_month", "period_year"})
})
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class PayrollPeriod {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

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

    @PrePersist
    protected void onCreate() {
        if (status == null) status = PayrollStatus.DRAFT;
    }
}
