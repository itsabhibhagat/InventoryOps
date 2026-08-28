package com.InventoryOps.auditservice.event;

import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

/**
 * One consumer group subscribed to every domain topic (architecture doc Section 15: "Audit Service
 * subscribes to all domain topics above... one consumer group, multiple topic subscriptions"). Audit
 * never produces any event of its own — it only ever reads.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class AuditEventConsumer {

    private final ObjectMapper objectMapper;
    private final AuditIngestService ingestService;

    @KafkaListener(
            topics = {
                    "${app.kafka.topic.organization-events:organization.events}",
                    "${app.kafka.topic.employee-events:employee.events}",
                    "${app.kafka.topic.inventory-events:inventory.events}",
                    "${app.kafka.topic.payroll-events:payroll.events}",
                    "${app.kafka.topic.payment-events:payment.events}"
            },
            groupId = "${spring.kafka.consumer.group-id:audit-service}")
    public void onMessage(String message) {
        EventEnvelope envelope;
        try {
            envelope = objectMapper.readValue(message, EventEnvelope.class);
        } catch (Exception e) {
            log.error("Unparseable audit-source message, skipping: {}", e.getMessage());
            return;
        }
        try {
            ingestService.ingest(envelope);
        } catch (Exception e) {
            // Never let one bad event stall the whole consumer group (Section 16: retries + DLQ is
            // the doc's fuller answer; a per-topic DLQ isn't wired up in this pass — see the
            // service's known-gaps note). Logged loud enough to actually notice.
            log.error("Failed to ingest event {} ({}): {}", envelope.eventId(), envelope.eventType(), e.getMessage(), e);
        }
    }
}
