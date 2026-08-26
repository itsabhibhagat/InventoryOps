package com.InventoryOps.payment.entity;

import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Provider-side payee registration cached per (organization, employee, bank account).
 *
 * <p>Why this exists: the previous implementation created a brand-new Razorpay Contact AND Fund
 * Account on every single payout. For a 500-employee monthly run that is 1,000 wasted provider
 * calls a month, a permanently growing pile of duplicate contacts on the provider dashboard, and
 * three sequential network round-trips added to every salary payment. A bank account belongs to an
 * employee for years, so it is registered once and reused — the payout call then becomes a single
 * request against a known fund account id.
 */
@Entity
@Table(name = "payee_account")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class PayeeAccount {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "organization_id", nullable = false)
    private UUID organizationId;

    @Column(name = "payee_employee_id", nullable = false, length = 50)
    private String payeeEmployeeId;

    @Column(name = "provider_type", nullable = false, length = 30)
    private String providerType;

    @Column(name = "account_number", nullable = false, length = 50)
    private String accountNumber;

    @Column(name = "ifsc", nullable = false, length = 20)
    private String ifsc;

    @Column(name = "payee_name", length = 200)
    private String payeeName;

    @Column(name = "provider_contact_id", length = 255)
    private String providerContactId;

    @Column(name = "provider_fund_account_id", length = 255)
    private String providerFundAccountId;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @Column(name = "last_used_at")
    private LocalDateTime lastUsedAt;

    @PrePersist
    protected void onCreate() {
        if (createdAt == null) createdAt = LocalDateTime.now();
    }
}
