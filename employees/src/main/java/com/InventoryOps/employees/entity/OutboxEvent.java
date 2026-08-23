package com.InventoryOps.employees.entity;

import com.InventoryOps.employees.enums.OutboxStatus;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.util.UUID;

/**
 * Outbox pattern (architecture doc Section 16/19): written in the SAME local transaction as the
 * employee row it accompanies, then relayed to Kafka asynchronously by {@link
 * com.InventoryOps.employees.event.OutboxRelayScheduler}. Replaces the old direct-HTTP forward to
 * Payroll (EventForwarderListener), which silently dropped the notification if Payroll happened to
 * be down at that exact moment — this guarantees the DB write and the event are never inconsistent,
 * without distributed transactions.
 */
@Entity
@Table(name = "outbox_event")
@Getter
@Setter
@NoArgsConstructor
public class OutboxEvent {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "organization_id", nullable = false)
    private UUID organizationId;

    @Column(nullable = false, length = 50)
    private String aggregateType;

    @Column(nullable = false, length = 50)
    private String aggregateId;

    @Column(nullable = false, length = 100)
    private String eventType;

    @Column(nullable = false)
    private int eventVersion = 1;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String payload;

    @Column(nullable = false, length = 100)
    private String kafkaKey;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private OutboxStatus status = OutboxStatus.PENDING;

    @Column(nullable = false)
    private int attempts = 0;

    @Column(nullable = false)
    private Instant createdAt = Instant.now();

    private Instant publishedAt;
}
