package com.InventoryOps.auditservice.event;

import com.InventoryOps.auditservice.entity.AuditEvent;
import com.InventoryOps.auditservice.repository.AuditEventRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Turns one consumed {@link EventEnvelope} into one immutable {@link AuditEvent} row. Every domain
 * topic feeds this the same way (Section 15: "Audit Service subscribes to all domain topics... and
 * derives audit records from them").
 *
 * <p>Two shapes handled differently:
 * <ul>
 *   <li>{@code event_type == "Audited"} — the producer already told us exactly what changed
 *       ({@link AuditedEnvelopePayload}); used verbatim.</li>
 *   <li>Everything else (a normal domain event like {@code EmployeeCreated}) — {@code resourceType}
 *       is inferred by stripping a known past-tense verb suffix off the event type name (best
 *       effort; a producer that cares about precision should emit an explicit {@code Audited}
 *       envelope instead, per {@link AuditedEnvelopePayload}'s javadoc), and the full payload is
 *       stored as {@code after} (there's no {@code before} for a fact that "just happened").</li>
 * </ul>
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class AuditIngestService {

    // Longest-first so e.g. "Deactivated" doesn't get mis-split as "…" + "ed" by a shorter match.
    private static final List<String> KNOWN_VERB_SUFFIXES = List.of(
            "Deactivated", "Transferred", "Recorded", "Processed", "Approved", "Calculated",
            "Completed", "Received", "Adjusted", "Refunded", "Reversed", "Created", "Updated",
            "Disabled", "Enabled", "Changed", "Issued", "Failed");

    private final AuditEventRepository repository;
    private final ObjectMapper objectMapper;

    @Transactional
    public void ingest(EventEnvelope envelope) {
        if (envelope.eventId() == null) {
            log.warn("Event with no event_id, cannot dedup — skipping: {}", envelope.eventType());
            return;
        }
        if (repository.existsByEventId(envelope.eventId())) {
            log.debug("Skipping already-ingested event {} ({})", envelope.eventId(), envelope.eventType());
            return;
        }
        if (envelope.organizationId() == null) {
            log.warn("Event {} ({}) has no organization_id, cannot attribute to a tenant — skipping",
                    envelope.eventId(), envelope.eventType());
            return;
        }

        AuditEvent row = "Audited".equals(envelope.eventType())
                ? fromAuditedEnvelope(envelope)
                : fromDomainEvent(envelope);

        repository.save(row);
    }

    private AuditEvent fromAuditedEnvelope(EventEnvelope envelope) {
        // convertValue(null, ...) returns null, not an empty instance — a malformed "Audited"
        // event with no payload at all must not NPE here; fall back to the generic path instead,
        // which tolerates a null payload fine (see fromDomainEvent/bestEffortActorId).
        if (envelope.payload() == null) {
            log.warn("Audited event {} has no payload, falling back to generic handling", envelope.eventId());
            return fromDomainEvent(envelope);
        }
        AuditedEnvelopePayload payload = objectMapper.convertValue(envelope.payload(), AuditedEnvelopePayload.class);
        AuditEvent row = baseRow(envelope);
        row.setUserId(payload.actorUserId());
        row.setAction(payload.action() != null ? payload.action() : envelope.eventType());
        row.setResourceType(payload.resourceType() != null ? payload.resourceType() : "Unknown");
        row.setResourceId(payload.resourceId() != null ? payload.resourceId() : envelope.aggregateId());
        row.setBeforeState(writeJsonOrNull(payload.before()));
        row.setAfterState(writeJsonOrNull(payload.after()));
        return row;
    }

    private AuditEvent fromDomainEvent(EventEnvelope envelope) {
        AuditEvent row = baseRow(envelope);
        row.setUserId(bestEffortActorId(envelope.payload()));
        row.setAction(envelope.eventType());
        row.setResourceType(inferResourceType(envelope.eventType()));
        row.setResourceId(envelope.aggregateId());
        row.setAfterState(writeJsonOrNull(envelope.payload()));
        return row;
    }

    private AuditEvent baseRow(EventEnvelope envelope) {
        AuditEvent row = new AuditEvent();
        row.setId(UUID.randomUUID());
        row.setEventId(envelope.eventId());
        row.setOrganizationId(envelope.organizationId());
        row.setOccurredAt(envelope.timestamp() != null ? envelope.timestamp() : Instant.now());
        row.setRecordedAt(Instant.now());
        // request_id is an HTTP-layer concept (Section 33's per-request tracing header) — events
        // don't carry one, only correlation_id (Section 34), so request_id stays null here on
        // purpose rather than being backfilled with something it isn't.
        row.setCorrelationId(envelope.correlationId() != null ? envelope.correlationId().toString() : null);
        row.setProducer(envelope.producer() != null ? envelope.producer() : "unknown");
        row.setResult("SUCCESS");
        return row;
    }

    static String inferResourceType(String eventType) {
        if (eventType == null) {
            return "Unknown";
        }
        for (String suffix : KNOWN_VERB_SUFFIXES) {
            if (eventType.endsWith(suffix) && eventType.length() > suffix.length()) {
                return eventType.substring(0, eventType.length() - suffix.length());
            }
        }
        return eventType;
    }

    private UUID bestEffortActorId(Map<String, Object> payload) {
        if (payload == null) {
            return null;
        }
        for (String key : List.of("actorUserId", "actor_user_id", "userId", "user_id")) {
            Object value = payload.get(key);
            if (value != null) {
                try {
                    return UUID.fromString(String.valueOf(value));
                } catch (IllegalArgumentException ignored) {
                    // Not a UUID (e.g. an EMP-XXXX code) — not an actor id we can store in this column.
                }
            }
        }
        return null;
    }

    private String writeJsonOrNull(Object value) {
        if (value == null) {
            return null;
        }
        try {
            return objectMapper.writeValueAsString(value);
        } catch (Exception e) {
            log.warn("Failed to serialize audit before/after state: {}", e.getMessage());
            return null;
        }
    }
}
