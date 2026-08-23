package com.InventoryOps.payment.event;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

/**
 * Common event envelope shape shared by every domain event (architecture doc Section 34). Must stay
 * wire-compatible with employees'/payroll's copies — this is what Payroll actually reads off
 * {@code payment.events} to mark a payslip PAID or FAILED.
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
    public static EventEnvelope of(UUID eventId, String eventType, UUID organizationId,
                                   String aggregateId, Map<String, Object> payload) {
        return new EventEnvelope(eventId, eventType, 1, organizationId,
                "payment-service", Instant.now(), null, aggregateId, payload);
    }
}
