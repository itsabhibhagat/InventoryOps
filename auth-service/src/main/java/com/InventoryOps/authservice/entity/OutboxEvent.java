package com.InventoryOps.authservice.entity;

import com.InventoryOps.authservice.enums.OutboxStatus;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.util.UUID;

/** Outbox pattern (Section 16/19) — same shape as employees/inventory-service's. */
@Entity
@Table(name = "outbox_event")
@Getter
@Setter
@NoArgsConstructor
public class OutboxEvent {

    @Id
    private UUID id;

    private String aggregateType;
    private String aggregateId;
    private String eventType;
    private int eventVersion = 1;

    @Column(columnDefinition = "TEXT")
    private String payload;

    private String kafkaKey;

    @Enumerated(EnumType.STRING)
    private OutboxStatus status = OutboxStatus.PENDING;

    private int attempts = 0;
    private Instant createdAt = Instant.now();
    private Instant publishedAt;

    @PrePersist
    void prePersist() {
        if (id == null) {
            id = UUID.randomUUID();
        }
    }
}
