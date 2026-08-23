package com.InventoryOps.employees.event;

import com.InventoryOps.employees.entity.OutboxEvent;
import com.InventoryOps.employees.repository.OutboxEventRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.UUID;

/**
 * Writes an event to the local outbox table, in the SAME transaction as the business write it
 * describes (architecture doc Section 16). Call this from within an existing @Transactional
 * service method, never on its own transaction — that's what makes the guarantee hold.
 */
@Component
public class OutboxWriter {

    private final OutboxEventRepository repository;
    private final ObjectMapper objectMapper;

    public OutboxWriter(OutboxEventRepository repository, ObjectMapper objectMapper) {
        this.repository = repository;
        this.objectMapper = objectMapper;
    }

    public void append(UUID organizationId, String aggregateType, String aggregateId,
                       String eventType, Map<String, Object> payload) {
        EventEnvelope envelope = EventEnvelope.of(eventType, 1, organizationId, aggregateId, payload);

        OutboxEvent event = new OutboxEvent();
        event.setOrganizationId(organizationId);
        event.setAggregateType(aggregateType);
        event.setAggregateId(aggregateId);
        event.setEventType(eventType);
        event.setEventVersion(1);
        // Partition/ordering key: employeeId, so all events for the same employee are processed
        // in order (mirrors inventory-service's organization_id:aggregate_id keying, Section 16).
        event.setKafkaKey(aggregateId);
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
