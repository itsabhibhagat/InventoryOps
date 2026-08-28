package com.InventoryOps.auditservice.dto;

import com.fasterxml.jackson.databind.JsonNode;

import java.time.Instant;
import java.util.UUID;

public final class AuditDtos {
    private AuditDtos() {
    }

    public record AuditEventResponse(
            UUID id,
            UUID eventId,
            UUID organizationId,
            UUID userId,
            String action,
            String resourceType,
            String resourceId,
            Instant occurredAt,
            String ipAddress,
            String requestId,
            String correlationId,
            String producer,
            JsonNode before,
            JsonNode after,
            String result
    ) {
    }
}
