package com.InventoryOps.payroll.event;

import com.InventoryOps.payroll.entity.OutboxEvent;
import com.InventoryOps.payroll.repository.OutboxEventRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

/**
 * Appends a payroll.events row inside the caller's existing transaction (Section 16). Must be
 * called from within an {@code @Transactional} service method — running it on its own transaction
 * would break the very guarantee it exists to provide.
 */
@Component
@RequiredArgsConstructor
public class OutboxWriter {

    private final OutboxEventRepository repository;
    private final ObjectMapper objectMapper;

    public void append(UUID organizationId, String aggregateType, String aggregateId,
                       String eventType, Map<String, Object> payload) {
        UUID eventId = UUID.randomUUID();
        EventEnvelope envelope = new EventEnvelope(eventId, eventType, 1, organizationId,
                "payroll-service", Instant.now(), null, aggregateId, payload);

        repository.save(OutboxEvent.builder()
                .eventId(eventId)
                .organizationId(organizationId)
                .aggregateType(aggregateType)
                .aggregateId(aggregateId)
                .eventType(eventType)
                .eventVersion(1)
                // Partition key is the organization: Section 16 requires per-organization ordering,
                // and payroll events for one org must be applied in the order they happened.
                .kafkaKey(organizationId.toString())
                .payload(writeJson(envelope))
                .build());
    }

    private String writeJson(EventEnvelope envelope) {
        try {
            return objectMapper.writeValueAsString(envelope);
        } catch (Exception e) {
            throw new IllegalStateException("Failed to serialize payroll outbox event", e);
        }
    }
}
