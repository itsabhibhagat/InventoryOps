package com.InventoryOps.payment.entity;

import com.InventoryOps.payment.enums.PaymentMode;
import com.InventoryOps.payment.enums.PaymentProviderType;
import com.InventoryOps.payment.enums.PaymentStatus;
import com.InventoryOps.payment.enums.PaymentType;
import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Entity
@Table(name = "payment_intent")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class PaymentIntent {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "payment_intent_id", unique = true, nullable = false, length = 50)
    private String paymentIntentId;

    @Column(name = "idempotency_key", unique = true, length = 255)
    private String idempotencyKey;

    @Enumerated(EnumType.STRING)
    @Column(name = "payment_type", nullable = false)
    private PaymentType paymentType;

    @Column(name = "reference_id", nullable = false, length = 100)
    private String referenceId;

    @Column(name = "organization_id", nullable = false, updatable = false)
    private UUID organizationId;

    /**
     * The bulk salary run this payout belongs to, when it came from a payroll batch. Null for
     * one-off payments (supplier payments, a single re-run of a failed salary item).
     */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "payout_batch_id")
    private PayoutBatch payoutBatch;

    @Column(name = "payee_employee_id", length = 50)
    private String payeeEmployeeId;

    @Column(name = "payee_name", length = 200)
    private String payeeName;

    @Column(name = "payee_bank_account", length = 50)
    private String payeeBankAccount;

    @Column(name = "payee_bank_name", length = 100)
    private String payeeBankName;

    @Column(name = "payee_ifsc", length = 20)
    private String payeeIfsc;

    @Column(nullable = false, precision = 14, scale = 2)
    private BigDecimal amount;

    @Column(nullable = false, length = 10)
    private String currency;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private PaymentStatus status;

    @Enumerated(EnumType.STRING)
    @Column(name = "provider_type", nullable = false)
    private PaymentProviderType providerType;

    @Enumerated(EnumType.STRING)
    @Column(name = "payment_mode")
    private PaymentMode paymentMode;

    @Column(name = "provider_reference", length = 255)
    private String providerReference;

    @Column(name = "provider_contact_id", length = 255)
    private String providerContactId;

    @Column(name = "provider_fund_account_id", length = 255)
    private String providerFundAccountId;

    @Column(name = "provider_payout_id", length = 255)
    private String providerPayoutId;

    @Column(name = "failure_reason", columnDefinition = "TEXT")
    private String failureReason;

    @Column(columnDefinition = "TEXT")
    private String metadata;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    @Column(name = "initiated_at")
    private LocalDateTime initiatedAt;

    @Column(name = "completed_at")
    private LocalDateTime completedAt;

    @Column(name = "reversed_at")
    private LocalDateTime reversedAt;

    @Column(name = "reconciled_at")
    private LocalDateTime reconciledAt;

    /**
     * Set when the provider call ended in a timeout or unparseable response — i.e. the money may or
     * may not have moved. Such a payout is deliberately NOT marked FAILED (that would invite a
     * duplicate re-payment); it stays open for the reconciliation poller to settle from the
     * provider's own record of truth.
     */
    @Column(name = "provider_outcome_unknown", nullable = false)
    @Builder.Default
    private boolean providerOutcomeUnknown = false;

    @Builder.Default
    @OneToMany(mappedBy = "paymentIntent", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<PaymentTransaction> transactions = new ArrayList<>();

    @Builder.Default
    @OneToMany(mappedBy = "paymentIntent", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<PaymentRefund> refunds = new ArrayList<>();

    @PrePersist
    protected void onCreate() {
        if (createdAt == null) {
            createdAt = LocalDateTime.now();
        }
        if (updatedAt == null) {
            updatedAt = LocalDateTime.now();
        }
        if (status == null) {
            status = PaymentStatus.CREATED;
        }
        if (currency == null) {
            currency = "INR";
        }
    }

    @PreUpdate
    protected void onUpdate() {
        updatedAt = LocalDateTime.now();
    }
}
