package com.InventoryOps.payroll.event;

import com.InventoryOps.payroll.dto.DeactivationEventPayload;
import com.InventoryOps.payroll.dto.EmployeeEventPayload;
import com.InventoryOps.payroll.entity.ProcessedEvent;
import com.InventoryOps.payroll.repository.ProcessedEventRepository;
import com.InventoryOps.payroll.service.EmployeeRefSyncService;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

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
@RequiredArgsConstructor
@Slf4j
public class EmployeeEventConsumer {

    private final ObjectMapper objectMapper;
    private final ProcessedEventRepository processedEventRepository;
    private final EmployeeRefSyncService employeeRefSyncService;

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

        switch (envelope.eventType()) {
            case "EmployeeCreated" -> employeeRefSyncService.handleEmployeeCreated(toEmployeePayload(envelope));
            case "EmployeeUpdated" -> employeeRefSyncService.handleEmployeeUpdated(toEmployeePayload(envelope));
            case "EmployeeDeactivated" -> employeeRefSyncService.handleEmployeeDeactivated(toDeactivationPayload(envelope));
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
