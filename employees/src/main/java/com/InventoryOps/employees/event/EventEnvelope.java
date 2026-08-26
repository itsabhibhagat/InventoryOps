package com.InventoryOps.employees.event;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

/**
 * Common event envelope shape shared by every domain event (architecture doc Section 34).
 *
 * <p>{@code organizationId} carries the owning tenant, which is what lets Payroll apply an
 * employee event to the right organization's local reference table instead of matching on a
 * globally-assumed-unique employee id.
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
    public static EventEnvelope of(String eventType, int eventVersion, UUID organizationId,
                                   String aggregateId, Map<String, Object> payload) {
        return new EventEnvelope(UUID.randomUUID(), eventType, eventVersion, organizationId,
                "employee-service", Instant.now(), null, aggregateId, payload);
    }
}
