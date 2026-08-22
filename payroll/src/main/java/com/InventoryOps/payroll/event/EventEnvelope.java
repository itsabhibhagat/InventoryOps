package com.InventoryOps.payroll.event;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

/**
 * Common event envelope shape shared by every domain event (architecture doc Section 34). Mirrors
 * employees' {@code EventEnvelope} — the two must stay wire-compatible since this is what's
 * actually read off employee.events.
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
}
