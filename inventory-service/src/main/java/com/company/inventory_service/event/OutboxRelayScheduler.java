package com.company.inventory_service.event;

import com.company.inventory_service.domain.OutboxEvent;
import com.company.inventory_service.domain.enums.OutboxStatus;
import com.company.inventory_service.repository.OutboxEventRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;

/**
 * Poller relay for the outbox pattern (architecture doc Section 16: "poller is cheaper/simpler for
 * Phase 1" than Debezium-style CDC). If Kafka is temporarily unavailable, rows simply stay PENDING
 * and are retried on the next tick — no data loss (Section 35).
 *
 * <p>An event is only ever left PENDING forever for a truly transient failure (Kafka down). A
 * message that can NEVER succeed — a producer-side serialization/size problem, an unreachable
 * broker for good — used to retry silently every tick indefinitely with no visibility. Now, after
 * {@code app.kafka.outbox.max-attempts} failed tries it's marked FAILED and logged at ERROR instead
 * of retried again, so it shows up as a real, actionable failure rather than infinite quiet noise.
 */
@Component
public class OutboxRelayScheduler {

    private static final Logger log = LoggerFactory.getLogger(OutboxRelayScheduler.class);
    private static final String TOPIC_PLACEHOLDER = "inventory.events";

    private final OutboxEventRepository repository;
    private final KafkaTemplate<String, String> kafkaTemplate;
    private final String topic;
    private final int batchSize;
    private final int maxAttempts;

    public OutboxRelayScheduler(OutboxEventRepository repository,
                                 KafkaTemplate<String, String> kafkaTemplate,
                                 @Value("${app.kafka.topic.inventory-events:" + TOPIC_PLACEHOLDER + "}") String topic,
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
                    // Left PENDING; retried on the next tick.
                }
            }
        }
    }
}
