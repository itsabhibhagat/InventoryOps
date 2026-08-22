package com.company.inventory_service.domain;

import com.company.inventory_service.domain.enums.OutboxStatus;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.UUID;

/**
 * Outbox pattern (architecture doc Section 16/19): written in the SAME local transaction as the
 * business write it accompanies, then relayed to Kafka asynchronously by {@link
 * com.company.inventory_service.event.OutboxRelayScheduler}. Guarantees the DB write and the event
 * are never inconsistent, without distributed transactions.
 */
@Entity
@Table(name = "outbox_event")
@Getter
@Setter
@NoArgsConstructor
public class OutboxEvent extends BaseEntity {

    private String aggregateType;
    private UUID aggregateId;
    private String eventType;
    private int eventVersion = 1;
    private UUID correlationId;

    @JdbcTypeCode(SqlTypes.JSON)
    private String payload;

    private String kafkaKey;

    @Enumerated(EnumType.STRING)
    private OutboxStatus status = OutboxStatus.PENDING;

    private int attempts = 0;
    private Instant publishedAt;
}
