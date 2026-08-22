package com.company.inventory_service.event;

import com.company.inventory_service.domain.OutboxEvent;
import com.company.inventory_service.repository.OutboxEventRepository;
import com.company.inventory_service.tenant.TenantContext;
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

    public void append(String aggregateType, UUID aggregateId, String eventType, Map<String, Object> payload) {
        UUID organizationId = TenantContext.getOrganizationId();
        EventEnvelope envelope = EventEnvelope.of(
                organizationId, eventType, 1, correlationIdOrNull(), aggregateId, payload);

        OutboxEvent event = new OutboxEvent();
        event.setOrganizationId(organizationId);
        event.setAggregateType(aggregateType);
        event.setAggregateId(aggregateId);
        event.setEventType(eventType);
        event.setEventVersion(1);
        event.setCorrelationId(envelope.correlationId());
        // Partition key: organization_id:aggregate_id for per-entity ordering (Section 16),
        // sufficient granularity for product-scoped inventory events.
        event.setKafkaKey(organizationId + ":" + aggregateId);
        event.setPayload(writeJson(envelope));
        repository.save(event);
    }

    private UUID correlationIdOrNull() {
        String raw = TenantContext.getCorrelationId();
        try {
            return raw == null ? null : UUID.fromString(raw);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private String writeJson(EventEnvelope envelope) {
        try {
            return objectMapper.writeValueAsString(envelope);
        } catch (Exception e) {
            throw new IllegalStateException("Failed to serialize outbox event payload", e);
        }
    }
}
