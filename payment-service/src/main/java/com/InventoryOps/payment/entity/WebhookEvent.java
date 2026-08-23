package com.InventoryOps.payment.entity;

import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;

/**
 * Append-only log of every provider callback received, keyed by the provider's own event id.
 *
 * <p>Two jobs. (1) Idempotency: payment providers retry webhooks aggressively and will happily
 * deliver the same "payout processed" three times; without a dedup key the same settlement gets
 * applied repeatedly. (2) Forensics: when a payout is disputed, the raw provider callback is the
 * evidence, so it is stored verbatim rather than only its parsed effect.
 */
@Entity
@Table(name = "webhook_event")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class WebhookEvent {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "provider_event_id", unique = true, nullable = false, length = 255)
    private String providerEventId;

    @Column(name = "provider_type", nullable = false, length = 30)
    private String providerType;

    @Column(name = "event_type", length = 100)
    private String eventType;

    @Column(name = "provider_payout_id", length = 255)
    private String providerPayoutId;

    @Column(name = "raw_payload", nullable = false, columnDefinition = "TEXT")
    private String rawPayload;

    @Column(name = "received_at", nullable = false)
    private LocalDateTime receivedAt;

    @Column(name = "processed_at")
    private LocalDateTime processedAt;

    @PrePersist
    protected void onCreate() {
        if (receivedAt == null) receivedAt = LocalDateTime.now();
    }
}
