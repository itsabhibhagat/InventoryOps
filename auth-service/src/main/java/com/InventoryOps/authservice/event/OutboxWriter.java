package com.InventoryOps.authservice.event;

import com.InventoryOps.authservice.entity.OutboxEvent;
import com.InventoryOps.authservice.repository.OutboxEventRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.UUID;

/**
 * Writes an event to the local outbox table, in the SAME transaction as the business write it
 * describes (architecture doc Section 16). Call this from within an existing @Transactional service
 * method, never on its own transaction — that's what makes the guarantee hold.
 */
@Component
public class OutboxWriter {

    private final OutboxEventRepository repository;
    private final ObjectMapper objectMapper;

    public OutboxWriter(OutboxEventRepository repository, ObjectMapper objectMapper) {
        this.repository = repository;
        this.objectMapper = objectMapper;
    }

    public void append(String aggregateType, UUID aggregateId, String eventType,
                        UUID organizationId, Map<String, Object> payload) {
        EventEnvelope envelope = EventEnvelope.of(organizationId, eventType, aggregateId, payload);

        OutboxEvent event = new OutboxEvent();
        event.setAggregateType(aggregateType);
        event.setAggregateId(aggregateId.toString());
        event.setEventType(eventType);
        event.setEventVersion(1);
        // organization_id as the Kafka key: guarantees per-organization ordering (Section 16).
        event.setKafkaKey(organizationId.toString());
        event.setPayload(writeJson(envelope));
        repository.save(event);
    }

    private String writeJson(EventEnvelope envelope) {
        try {
            return objectMapper.writeValueAsString(envelope);
        } catch (Exception e) {
            throw new IllegalStateException("Failed to serialize outbox event payload", e);
        }
    }
}
