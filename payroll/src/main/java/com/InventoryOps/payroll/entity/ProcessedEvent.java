package com.InventoryOps.payroll.entity;

import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Dedup record for the employee.events Kafka consumer (architecture doc Section 16: "every event
 * carries a stable event_id; consumers maintain a processed_event_id dedup table ... so redelivery
 * is safe"). At-least-once delivery is assumed — a rebalance or retry can redeliver the same
 * message, and this table is what makes that a safe no-op instead of a duplicate EmployeeRef write.
 */
@Entity
@Table(name = "processed_event")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class ProcessedEvent {
    @Id
    private UUID eventId;

    @Column(nullable = false, length = 100)
    private String eventType;

    @Column(nullable = false)
    private LocalDateTime processedAt;
}
