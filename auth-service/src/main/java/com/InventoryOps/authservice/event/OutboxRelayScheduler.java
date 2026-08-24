package com.InventoryOps.authservice.event;

import com.InventoryOps.authservice.entity.OutboxEvent;
import com.InventoryOps.authservice.enums.OutboxStatus;
import com.InventoryOps.authservice.repository.OutboxEventRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;

/**
 * Poller relay for the outbox pattern (architecture doc Section 16). If Kafka is temporarily
 * unavailable, rows simply stay PENDING and are retried on the next tick — no data loss (Section 35).
 */
@Component
@Slf4j
public class OutboxRelayScheduler {

    private static final String TOPIC_PLACEHOLDER = "organization.events";

    private final OutboxEventRepository repository;
    private final KafkaTemplate<String, String> kafkaTemplate;
    private final String topic;
    private final int batchSize;
    private final int maxAttempts;

    public OutboxRelayScheduler(OutboxEventRepository repository,
                                 KafkaTemplate<String, String> kafkaTemplate,
                                 @Value("${app.kafka.topic.organization-events:" + TOPIC_PLACEHOLDER + "}") String topic,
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
        List<OutboxEvent> pending =
                repository.findAllByStatusOrderByCreatedAtAsc(OutboxStatus.PENDING, PageRequest.of(0, batchSize));
        for (OutboxEvent event : pending) {
            try {
                kafkaTemplate.send(topic, event.getKafkaKey(), event.getPayload()).get();
                event.setStatus(OutboxStatus.PUBLISHED);
                event.setPublishedAt(Instant.now());
            } catch (Exception e) {
                event.setAttempts(event.getAttempts() + 1);
                if (event.getAttempts() >= maxAttempts) {
                    event.setStatus(OutboxStatus.FAILED);
                    log.error("Outbox event {} ({}) permanently FAILED after {} attempts: {}",
                            event.getId(), event.getEventType(), event.getAttempts(), e.getMessage());
                } else {
                    log.warn("Failed to relay outbox event {} (attempt {}/{}): {}",
                            event.getId(), event.getAttempts(), maxAttempts, e.getMessage());
                }
            }
        }
    }
}
