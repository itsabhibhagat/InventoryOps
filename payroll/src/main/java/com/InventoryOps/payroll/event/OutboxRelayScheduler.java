package com.InventoryOps.payroll.event;

import com.InventoryOps.payroll.entity.OutboxEvent;
import com.InventoryOps.payroll.enums.OutboxStatus;
import com.InventoryOps.payroll.repository.OutboxEventRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;

/** Poller relay for payroll.events (Section 16 — poller over CDC for Phase 1). */
@Component
@Slf4j
public class OutboxRelayScheduler {

    private final OutboxEventRepository repository;
    private final KafkaTemplate<String, String> kafkaTemplate;
    private final String topic;
    private final int batchSize;
    private final int maxAttempts;

    public OutboxRelayScheduler(OutboxEventRepository repository,
                                KafkaTemplate<String, String> kafkaTemplate,
                                @Value("${app.kafka.topic.payroll-events:payroll.events}") String topic,
                                @Value("${app.kafka.outbox.batch-size:100}") int batchSize,
                                @Value("${app.kafka.outbox.max-attempts:10}") int maxAttempts) {
        this.repository = repository;
        this.kafkaTemplate = kafkaTemplate;
        this.topic = topic;
        this.batchSize = batchSize;
        this.maxAttempts = maxAttempts;
    }

    @Scheduled(fixedDelayString = "${app.kafka.outbox.relay-fixed-delay-ms:2000}")
    @Transactional
    public void relay() {
        List<OutboxEvent> pending = repository.findAllByStatusOrderByCreatedAtAsc(
                OutboxStatus.PENDING, PageRequest.of(0, batchSize));
        for (OutboxEvent event : pending) {
            try {
                kafkaTemplate.send(topic, event.getKafkaKey(), event.getPayload()).get();
                event.setStatus(OutboxStatus.PUBLISHED);
                event.setPublishedAt(Instant.now());
            } catch (Exception e) {
                event.setAttempts(event.getAttempts() + 1);
                if (event.getAttempts() >= maxAttempts) {
                    event.setStatus(OutboxStatus.FAILED);
                    log.error("payroll.events outbox {} ({}) permanently FAILED after {} attempts: {}",
                            event.getEventId(), event.getEventType(), event.getAttempts(), e.getMessage());
                } else {
                    log.warn("Failed to relay payroll event {} (attempt {}/{}): {}",
                            event.getEventId(), event.getAttempts(), maxAttempts, e.getMessage());
                }
            }
        }
    }
}
