package com.InventoryOps.payment.entity;

import com.InventoryOps.payment.enums.PayoutBatchStatus;
import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;

/**
 * One bulk salary disbursement — typically one payroll period for one organization. Groups the
 * per-employee {@link PaymentIntent}s so Finance can see "the October salary run" as a single
 * object with a settled/failed count, instead of scrolling a flat payment list.
 */
@Entity
@Table(name = "payout_batch")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class PayoutBatch {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "batch_id", unique = true, nullable = false, length = 50)
    private String batchId;

    @Column(name = "organization_id", nullable = false)
    private UUID organizationId;

    /** Payroll's own reference for this run (e.g. payroll period id) — lets Payroll re-find its batch. */
    @Column(name = "source_reference_id", length = 100)
    private String sourceReferenceId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private PayoutBatchStatus status;

    @Column(name = "total_items", nullable = false)
    @Builder.Default
    private int totalItems = 0;

    @Column(name = "succeeded_items", nullable = false)
    @Builder.Default
    private int succeededItems = 0;

    @Column(name = "failed_items", nullable = false)
    @Builder.Default
    private int failedItems = 0;

    @Column(name = "total_amount", nullable = false, precision = 16, scale = 2)
    @Builder.Default
    private BigDecimal totalAmount = BigDecimal.ZERO;

    @Column(nullable = false, length = 10)
    @Builder.Default
    private String currency = "INR";

    @Column(name = "created_by")
    private UUID createdBy;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @Column(name = "completed_at")
    private LocalDateTime completedAt;

    @PrePersist
    protected void onCreate() {
        if (createdAt == null) createdAt = LocalDateTime.now();
        if (status == null) status = PayoutBatchStatus.CREATED;
    }
}
