package com.InventoryOps.auditservice.event;

import java.util.UUID;

/**
 * Shape of the {@code payload} field when {@code event_type == "Audited"} — the explicit envelope
 * every producing service emits alongside its domain event for audit-sensitive changes (service
 * enable/disable, role/permission changes — architecture doc Section 16's note under Kafka topics).
 * A superset of the doc's minimal {@code Audited{action, before, after}} example: {@code
 * resourceType}/{@code resourceId} are included too since {@link com.InventoryOps.auditservice.entity.AuditEvent}
 * has them as first-class, indexed columns — inferring them from a generic domain event is a
 * best-effort heuristic ({@link AuditIngestService}), but a producer that already knows exactly what
 * it changed should just say so.
 */
public record AuditedEnvelopePayload(
        String action,
        String resourceType,
        String resourceId,
        UUID actorUserId,
        Object before,
        Object after
) {
}
