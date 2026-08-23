package com.InventoryOps.payroll.event;

import com.InventoryOps.payroll.dto.DeactivationEventPayload;
import com.InventoryOps.payroll.dto.EmployeeEventPayload;
import com.InventoryOps.payroll.entity.ProcessedEvent;
import com.InventoryOps.payroll.repository.ProcessedEventRepository;
import com.InventoryOps.payroll.service.EmployeeRefSyncService;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Consumes employee.events (architecture doc Section 13/16), replacing the old
 * {@code /internal/v1/events/*} HTTP webhook Employee Service pushed to directly. Employee Service
 * keeps writing to its own outbox regardless of whether Payroll is up; this listener resumes from
 * its last committed offset on recovery, so no EmployeeCreated/Updated/Deactivated event is lost
 * to a Payroll outage (Section 19).
 *
 * <p>Idempotent by {@code event_id} (Section 16) — Kafka's at-least-once delivery means a rebalance
 * or retry can redeliver the same message, and {@link ProcessedEventRepository} is what makes that
 * a safe no-op instead of a duplicate write.
 */
@Component
@Slf4j
public class EmployeeEventConsumer {

    private final ObjectMapper objectMapper;
    private final ProcessedEventRepository processedEventRepository;
    private final EmployeeRefSyncService employeeRefSyncService;
    private final UUID legacyOrganizationId;

    public EmployeeEventConsumer(ObjectMapper objectMapper,
                                 ProcessedEventRepository processedEventRepository,
                                 EmployeeRefSyncService employeeRefSyncService,
                                 @org.springframework.beans.factory.annotation.Value(
                                         "${app.tenant.legacy-org-id:00000000-0000-0000-0000-000000000001}")
                                 String legacyOrganizationId) {
        this.objectMapper = objectMapper;
        this.processedEventRepository = processedEventRepository;
        this.employeeRefSyncService = employeeRefSyncService;
        this.legacyOrganizationId = (legacyOrganizationId == null || legacyOrganizationId.isBlank())
                ? null : UUID.fromString(legacyOrganizationId.trim());
    }

    @KafkaListener(topics = "${app.kafka.topic.employee-events:employee.events}",
            groupId = "${spring.kafka.consumer.group-id:payroll-service-employee-events}")
    @Transactional
    public void onMessage(String message) {
        EventEnvelope envelope;
        try {
            envelope = objectMapper.readValue(message, EventEnvelope.class);
        } catch (Exception e) {
            log.error("Failed to parse employee.events message, skipping: {}", e.getMessage());
            return;
        }

        if (processedEventRepository.existsById(envelope.eventId())) {
            log.info("Skipping already-processed event {} ({})", envelope.eventId(), envelope.eventType());
            return;
        }

        // The organization comes from the event envelope, not from any ambient request context —
        // this consumer runs on a Kafka thread with no request and no TenantFilter. Older events
        // published before Employee Service was tenant-aware carry no organization; those are
        // attributed to the configured legacy organization rather than silently dropped.
        UUID organizationId = envelope.organizationId() != null ? envelope.organizationId() : legacyOrganizationId;
        if (organizationId == null) {
            log.error("employee.events message {} has no organizationId and no legacy fallback is "
                    + "configured (app.tenant.legacy-org-id) — skipping", envelope.eventId());
            return;
        }

        switch (envelope.eventType()) {
            case "EmployeeCreated" -> employeeRefSyncService.handleEmployeeCreated(organizationId, toEmployeePayload(envelope));
            case "EmployeeUpdated" -> employeeRefSyncService.handleEmployeeUpdated(organizationId, toEmployeePayload(envelope));
            case "EmployeeDeactivated" -> employeeRefSyncService.handleEmployeeDeactivated(organizationId, toDeactivationPayload(envelope));
            default -> log.warn("Unrecognized event type on employee.events: {}", envelope.eventType());
        }

        processedEventRepository.save(ProcessedEvent.builder()
                .eventId(envelope.eventId())
                .eventType(envelope.eventType())
                .processedAt(LocalDateTime.now())
                .build());
    }

    private EmployeeEventPayload toEmployeePayload(EventEnvelope envelope) {
        return objectMapper.convertValue(envelope.payload(), EmployeeEventPayload.class);
    }

    private DeactivationEventPayload toDeactivationPayload(EventEnvelope envelope) {
        return objectMapper.convertValue(envelope.payload(), DeactivationEventPayload.class);
    }
}
