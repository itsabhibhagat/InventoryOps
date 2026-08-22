package com.company.inventory_service.event;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

/** Common event envelope shape shared by every domain event (architecture doc Section 34). */
public record EventEnvelope(
        UUID eventId,
        String eventType,
        int eventVersion,
        UUID organizationId,
        String producer,
        Instant timestamp,
        UUID correlationId,
        UUID aggregateId,
        Map<String, Object> payload
) {
    public static EventEnvelope of(UUID organizationId, String eventType, int eventVersion,
                                    UUID correlationId, UUID aggregateId, Map<String, Object> payload) {
        return new EventEnvelope(UUID.randomUUID(), eventType, eventVersion, organizationId,
                "inventory-service", Instant.now(), correlationId, aggregateId, payload);
    }
}
