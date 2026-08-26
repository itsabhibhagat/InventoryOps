package com.InventoryOps.payment.event;

import com.InventoryOps.payment.enums.OutboxStatus;
import com.InventoryOps.payment.entity.PaymentEventOutbox;
import com.InventoryOps.payment.repository.PaymentEventOutboxRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

@Component
@RequiredArgsConstructor
@Slf4j
public class PaymentEventOutboxRelay {

    private final PaymentEventOutboxRepository outboxRepository;
    private final KafkaTemplate<String, String> kafkaTemplate;
    
    @Value("${app.kafka.topic.payment-events:payment.events}") 
    private String topic;
    
    @Value("${app.kafka.outbox.max-attempts:10}") 
    private int maxAttempts;

    @Scheduled(fixedDelayString = "${app.kafka.outbox.relay-fixed-delay-ms:2000}")
    @Transactional
    public void relayOutboxEvents() {
        List<PaymentEventOutbox> pending = outboxRepository.findTop100ByStatusOrderByCreatedAtAsc(OutboxStatus.PENDING);
        if (pending.isEmpty()) return;

        for (PaymentEventOutbox event : pending) {
            try {
                kafkaTemplate.send(topic, event.getAggregateId(), event.getPayload()).get();
                event.setStatus(OutboxStatus.SENT);
                event.setSentAt(LocalDateTime.now());
                log.debug("Published {} for {}", event.getEventType(), event.getAggregateId());
            } catch (Exception e) {
                event.setAttemptCount(event.getAttemptCount() + 1);
                if (event.getAttemptCount() >= maxAttempts) {
                    event.setStatus(OutboxStatus.FAILED);
                    log.error("Outbox event {} FAILED after {} attempts: {}", event.getEventId(), maxAttempts, e.getMessage());
                } else {
                    log.warn("Outbox relay attempt {} failed for {}: {}", event.getAttemptCount(), event.getEventId(), e.getMessage());
                }
            }
            outboxRepository.save(event);
        }
    }
}
