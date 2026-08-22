package com.InventoryOps.employees.event;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

/**
 * Common event envelope shape shared by every domain event (architecture doc Section 34).
 *
 * <p>{@code organizationId} is nullable for now: employees isn't tenant-scoped yet (a known,
 * separately-tracked gap against Section 4 — multi-tenancy retrofit is a larger effort of its own).
 * Once it lands, this field starts carrying a real value with no envelope/consumer shape change.
 */
public record EventEnvelope(
        UUID eventId,
        String eventType,
        int eventVersion,
        UUID organizationId,
        String producer,
        Instant timestamp,
        UUID correlationId,
        String aggregateId,
        Map<String, Object> payload
) {
    public static EventEnvelope of(String eventType, int eventVersion, String aggregateId,
                                    Map<String, Object> payload) {
        return new EventEnvelope(UUID.randomUUID(), eventType, eventVersion, null,
                "employee-service", Instant.now(), null, aggregateId, payload);
    }
}
