package com.InventoryOps.auditservice.event;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

/**
 * Common event envelope shape shared by every domain event (architecture doc Section 34) — mirrors
 * every producing service's own {@code EventEnvelope}, since this is what's actually read off the
 * wire. {@code aggregateId} is a plain String (not UUID): some producers key aggregates by a
 * business id (e.g. employees' {@code EMP-XXXX} codes), not always a UUID.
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
