package com.InventoryOps.payroll.entity;

import com.InventoryOps.payroll.enums.OutboxStatus;
import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;
import java.util.UUID;

/**
 * Outbox row for payroll.events (Section 16). Written in the same local transaction as the payroll
 * state change it describes, then relayed to Kafka by a poller — so "payroll was approved" and the
 * event announcing it can never disagree, without a distributed transaction.
 *
 * <p>Payroll previously published nothing at all: the topic {@code payroll.events} existed in the
 * architecture and in no code, which left Audit with no record of who approved or processed a
 * payroll run.
 */
@Entity
@Table(name = "outbox_event")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class OutboxEvent {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "event_id", nullable = false, unique = true, updatable = false)
    private UUID eventId;

    @Column(name = "organization_id", nullable = false)
    private UUID organizationId;

    @Column(name = "aggregate_type", nullable = false, length = 50)
    private String aggregateType;

    @Column(name = "aggregate_id", nullable = false, length = 50)
    private String aggregateId;

    @Column(name = "event_type", nullable = false, length = 100)
    private String eventType;

    @Column(name = "event_version", nullable = false)
    @Builder.Default
    private int eventVersion = 1;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String payload;

    @Column(name = "kafka_key", nullable = false, length = 100)
    private String kafkaKey;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    @Builder.Default
    private OutboxStatus status = OutboxStatus.PENDING;

    @Column(nullable = false)
    @Builder.Default
    private int attempts = 0;

    @Column(name = "created_at", nullable = false)
    @Builder.Default
    private Instant createdAt = Instant.now();

    @Column(name = "published_at")
    private Instant publishedAt;
}
